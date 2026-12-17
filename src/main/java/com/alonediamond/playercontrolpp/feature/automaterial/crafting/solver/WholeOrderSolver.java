package com.alonediamond.playercontrolpp.feature.automaterial.crafting.solver;

import com.alonediamond.playercontrolpp.feature.automaterial.crafting.solver.BatchLayout.Group;
import com.alonediamond.playercontrolpp.feature.automaterial.crafting.solver.BatchLayout.Share;
import com.alonediamond.playercontrolpp.feature.automaterial.crafting.solver.SupplyModel.Action;
import com.alonediamond.playercontrolpp.feature.automaterial.crafting.solver.SupplyModel.Goal;
import com.alonediamond.playercontrolpp.feature.automaterial.crafting.solver.SupplyModel.Delivery;
import com.alonediamond.playercontrolpp.feature.automaterial.crafting.solver.SupplyModel.Make;
import com.alonediamond.playercontrolpp.feature.automaterial.crafting.solver.SupplyModel.Mode;
import com.alonediamond.playercontrolpp.feature.automaterial.crafting.solver.SupplyModel.Plan;
import com.alonediamond.playercontrolpp.feature.automaterial.crafting.solver.SupplyModel.Recipe;
import com.alonediamond.playercontrolpp.feature.automaterial.crafting.solver.SupplyModel.Request;
import com.alonediamond.playercontrolpp.feature.automaterial.crafting.solver.SupplyModel.Result;
import com.alonediamond.playercontrolpp.feature.automaterial.crafting.solver.SupplyModel.Score;
import com.alonediamond.playercontrolpp.feature.automaterial.crafting.solver.SupplyModel.Source;
import com.alonediamond.playercontrolpp.feature.automaterial.crafting.solver.SupplyModel.Status;
import com.alonediamond.playercontrolpp.feature.automaterial.crafting.solver.SupplyModel.Take;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.LongConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * 对整单按允许的制作层数倒推。第 d 层的每种需求可由本层多个配方和上一层的现货共同满足。
 * 同层制作只消费上一层的物品，所以顺序回放一定有种子，互转与跨目标余料都无需特判。
 */
public final class WholeOrderSolver {
    // 记忆表满时继续搜索；这个值只影响重复工作量，不影响可交付的计划或最优性。
    private static final int MEMO_ENTRIES = 32_768;
    // 每层试算的节点上限。包含可替换格时，正式搜索也先比较这么多节点再考虑 5% 提前结束。
    private static final int SHALLOW_PROBE_NODES = 2048;
    private record Stage(int level, Map<String, Long> due, Map<String, Long> earlier, int recipeIndex) {}
    private record History(List<? extends Action> actions, History later) {}
    private record Path(long crafts, History history) {}
    private record BoxBound(long largest, int cheapest, boolean exclusive) {}
    private final Request request;
    private final Set<String> variants;
    private final BooleanSupplier expired;
    private final Consumer<Delivery> publish;
    private final Map<String, Long> wanted;
    private Delivery incumbent;
    private OrderCostBounds bounds;
    private boolean nearOptimal;
    private final Map<String, List<Integer>> sources = new HashMap<>();
    private final Map<String, BoxBound> boxBounds = new HashMap<>();
    private final Map<String, List<BatchLayout>> recipes = new HashMap<>();
    private final List<Map<String, Long>> capacities = new ArrayList<>();
    private final List<Set<BatchLayout>> byHeight = new ArrayList<>();
    private final Map<Stage, Long> cheapestPrefix = new HashMap<>();
    private final Deque<Runnable> pending = new ArrayDeque<>();
    private Map<String, Long> delivery;
    private long[] laterSourceUnits;
    private Plan best;
    private long explored;

    private WholeOrderSolver(Request request, BooleanSupplier expired, Consumer<Delivery> publish) {
        this.request = request;
        this.variants = request.catalog().variantItems();
        this.expired = expired;
        this.publish = publish;
        this.wanted = goals();
    }

    public static Result solve(Request request) {
        if (request.mode() != Mode.PREPARE) throw new IllegalArgumentException("整单精确求解需要成品目标");
        WholeOrderSolver solver = new WholeOrderSolver(request, null, null);
        if (solver.index()) solver.search(solver.wanted, request.depth(), false);
        if (solver.cancelled()) return new Result(Status.UNKNOWN_LIMIT, null, solver.explored, List.of());
        return solver.result();
    }

    /** 只在全单已证不可行后缩小交付量。每次可行性试算都重新联合分配所有已选目标，直到最后才选成本最低的方案。 */
    public static Delivery planForGathering(Request request, boolean preferFinished) {
        return planForGathering(request, preferFinished, null, null);
    }

    /** 限时模式发布完整、不可变的候选，客户端到点可直接接手。取消整单时调用者丢弃整个任务。 */
    public static Delivery planForGathering(Request request, boolean preferFinished, BooleanSupplier expired,
                                           Consumer<Delivery> publish) {
        if (request.mode() != Mode.PREPARE) throw new IllegalArgumentException("整单精确求解需要成品目标");
        WholeOrderSolver solver = new WholeOrderSolver(request, expired, publish);
        return solver.gather(preferFinished);
    }

    private Delivery gather(boolean preferFinished) {
        Map<String, Long> selected = wanted;
        if (index()) {
            if (expired != null && !wanted.isEmpty()) seedCrafts(preferFinished);
            if (!cancelled() && !search(wanted, deliveryDepth(wanted, preferFinished), false) && !cancelled()) {
                selected = attainable(wanted, preferFinished);
                if (!selected.isEmpty() && !cancelled()) search(selected, deliveryDepth(selected, preferFinished), false);
            }
        } else {
            selected = Map.of();
        }
        if (cancelled()) {
            if (!Thread.currentThread().isInterrupted() && incumbent != null) {
                Result limited = new Result(Status.FEASIBLE_LIMIT, incumbent.result().plan(), explored, List.of());
                return new Delivery(limited, incumbent.units(), incumbent.partial());
            }
            return new Delivery(new Result(Status.UNKNOWN_LIMIT, null, explored, List.of()), Map.of(), false);
        }
        return new Delivery(result(), selected, !selected.equals(wanted));
    }

    /** 先保留可直接提货的清单，再短试一、二层制作。试算预算只用于尽早取得候选，不参与证优剪枝。 */
    private void seedCrafts(boolean preferFinished) {
        for (int level = 1; level <= Math.min(request.depth(), 2) && !cancelled(); level++) {
            Map<String, Long> subset = clipped(wanted, level);
            if (subset.isEmpty()) continue;
            if (incumbent != null && incumbent.units().equals(wanted) && variants.isEmpty()) break;
            if (preferFinished && covered(subset, 0)) continue;
            search(subset, level, true, SHALLOW_PROBE_NODES);
        }
    }

    private Map<String, Long> clipped(Map<String, Long> goals, int level) {
        Map<String, Long> clipped = new LinkedHashMap<>();
        goals.forEach((item, units) -> {
            long maximum = Math.min(units, capacities.get(level).getOrDefault(item, 0L));
            if (maximum > 0) clipped.put(item, maximum);
        });
        return clipped;
    }

    private int deliveryDepth(Map<String, Long> goals, boolean preferFinished) {
        return preferFinished && covered(goals, 0) ? 0 : request.depth();
    }

    private boolean covered(Map<String, Long> goals, int level) {
        return goals.entrySet().stream().allMatch(entry ->
                entry.getValue() <= capacities.get(level).getOrDefault(entry.getKey(), 0L));
    }

    private Map<String, Long> goals() {
        Map<String, Long> goals = new LinkedHashMap<>();
        for (Goal goal : request.goals()) goals.merge(goal.item(), (long) goal.units(), Math::addExact);
        return goals;
    }

    private Map<String, Long> attainable(Map<String, Long> wanted, boolean preferFinished) {
        Map<String, Long> clipped = clipped(wanted, request.depth());
        if (clipped.isEmpty() || cancelled()) return Map.of();
        if (!clipped.equals(wanted) && (covered(clipped, 0) || search(clipped, request.depth(), true))) return clipped;

        // 共享原料时，沿清单顺序依次最大化可交付数量。能交付 N 件就能交付更少，可用二分探测。
        Map<String, Long> kept = new LinkedHashMap<>();
        for (Map.Entry<String, Long> entry : clipped.entrySet()) {
            if (cancelled()) break;
            String item = entry.getKey();
            long high = entry.getValue();
            kept.put(item, high);
            if (search(kept, deliveryDepth(kept, preferFinished), true)) continue;
            long low = 0;
            high--;
            while (low < high && !cancelled()) {
                long probe = low + (high - low + 1) / 2;
                kept.put(item, probe);
                if (search(kept, deliveryDepth(kept, preferFinished), true)) low = probe;
                else high = probe - 1;
            }
            if (low == 0) kept.remove(item);
            else kept.put(item, low);
        }
        return kept;
    }

    private boolean search(Map<String, Long> goals, int level, boolean firstFeasible) {
        return search(goals, level, firstFeasible, Long.MAX_VALUE);
    }

    private boolean search(Map<String, Long> goals, int level, boolean firstFeasible, long nodes) {
        // 浅层试算另起搜索；最终优化才可继承其他层数对同一交付量给出的可行上界。
        best = !firstFeasible && incumbent != null && incumbent.units().equals(goals) ? incumbent.result().plan() : null;
        nearOptimal = false;
        pending.clear();
        cheapestPrefix.clear();
        delivery = new TreeMap<>(goals);
        // 一项连乐观上界都达不到就能判整单无解，避免先枚举清单前面的大标签配方。
        if (!covered(delivery, level)) return false;
        Score goalBound = firstFeasible ? null : goalBound(level);
        long startNodes = explored;
        Stage initial = new Stage(level, delivery, Map.of(), 0);
        pending.push(() -> expand(initial, new Path(0, null)));
        while (!pending.isEmpty() && !cancelled() && nodes-- > 0) {
            if (best != null) {
                if (firstFeasible || best.score().equals(goalBound)) break;
                // 铁锭等固定投入会稀释整单压力差。可替换格先给深层分支一轮比较机会，仍遵守总期限。
                boolean comparedVariants = level == 0 || variants.isEmpty() || explored - startNodes >= SHALLOW_PROBE_NODES;
                if (expired != null && comparedVariants && OrderCostBounds.withinFivePercent(best.score(), goalBound)) {
                    nearOptimal = true;
                    break;
                }
            }
            explored++;
            pending.pop().run();
        }
        return best != null && !cancelled();
    }

    private Result result() {
        Status status = best == null ? Status.NO_PLAN_IN_MODEL : Status.BEST_IN_MODEL;
        return new Result(nearOptimal ? Status.WITHIN_FIVE_PERCENT : status, best, explored, List.of());
    }

    private boolean cancelled() { return Thread.currentThread().isInterrupted() || expired != null && expired.getAsBoolean(); }

    private Score goalBound(int level) {
        Score cost = bounds.estimate(level, delivery, Map.of(), 0);
        Map<String, Long> mustFetch = new TreeMap<>();
        delivery.forEach((item, count) -> {
            if (level == 0 || !recipes.containsKey(item)) mustFetch.put(item, count);
        });
        return new Score(cost.protectedUnits(), cost.pressure(),
                saturatedAdd(cost.operations(), minimumVisitCost(mustFetch, 0, Set.of())));
    }

    private boolean index() {
        Map<String, Long> stock = new HashMap<>();
        for (int i = 0; i < request.stock().size(); i++) {
            if (cancelled()) return false;
            Source source = request.stock().get(i);
            if (source.count() == 0) continue;
            stock.merge(source.item(), (long) source.count(), Math::addExact);
            sources.computeIfAbsent(source.item(), key -> new ArrayList<>()).add(i);
        }
        for (Map.Entry<String, Integer> floor : request.floors().entrySet()) {
            if (stock.merge(floor.getKey(), -(long) floor.getValue(), Math::addExact) < 0) return false;
        }
        laterSourceUnits = new long[request.stock().size()];
        Map<String, String> firstItem = new HashMap<>();
        Set<String> sharedBoxes = new HashSet<>();
        for (Source row : request.stock()) {
            if (row.visitCost() == 0 || row.count() == 0) continue;
            String previous = firstItem.putIfAbsent(row.box(), row.item());
            if (previous != null && !previous.equals(row.item())) sharedBoxes.add(row.box());
        }
        for (Map.Entry<String, List<Integer>> source : sources.entrySet()) {
            source.getValue().sort(Comparator.comparingInt((Integer row) -> request.stock().get(row).visitCost())
                    .thenComparing(row -> request.stock().get(row).count(), Comparator.reverseOrder()));
            Map<String, Long> perBox = new HashMap<>();
            long later = 0;
            int cheapest = Integer.MAX_VALUE;
            long largest = 0;
            boolean exclusive = true;
            for (int row : source.getValue().reversed()) {
                if (cancelled()) return false;
                Source location = request.stock().get(row);
                laterSourceUnits[row] = later;
                later += location.count();
                if (location.visitCost() == 0) continue;
                largest = Math.max(largest, perBox.merge(location.box(), (long) location.count(), Long::sum));
                cheapest = Math.min(cheapest, location.visitCost());
                exclusive &= !sharedBoxes.contains(location.box());
            }
            boxBounds.put(source.getKey(), new BoxBound(largest, cheapest, exclusive));
        }
        capacities.add(stock);
        bounds = new OrderCostBounds(stock, request.preferKeeping());
        // 现货只依赖第零层。先发布可兑现的方案，再花时间展开含大量替代材料的配方。
        if (expired != null && !wanted.isEmpty()) {
            Map<String, Long> ready = clipped(wanted, 0);
            if (!ready.isEmpty()) search(ready, 0, true);
            if (cancelled()) return false;
        }
        Set<String> previousHeight = new HashSet<>();
        stock.forEach((item, count) -> { if (count > 0) previousHeight.add(item); });
        byHeight.add(Set.of());
        for (Recipe recipe : request.catalog().recipes()) {
            if (!request.stopAt().contains(recipe.output())) {
                recipes.computeIfAbsent(recipe.output(), key -> new ArrayList<>()).add(new BatchLayout(recipe));
            }
        }
        // 各配方独占上一层全部库存来估算。共用原料会被重复计算，因此只可用作「最多可有」的剪枝上界。
        for (int layer = 1; layer <= request.depth(); layer++) {
            Map<String, Long> previous = capacities.getLast();
            Map<String, Long> next = new HashMap<>(stock);
            Set<String> thisHeight = new HashSet<>();
            Set<BatchLayout> layouts = new HashSet<>();
            for (List<BatchLayout> alternatives : recipes.values()) {
                if (cancelled()) return false;
                for (BatchLayout layout : alternatives) {
                    long operations = possible(layout, previous, Map.of());
                    if (operations > 0 && layout.groups.stream().anyMatch(group ->
                            group.choices().stream().anyMatch(previousHeight::contains))) {
                        layouts.add(layout);
                        thisHeight.add(layout.recipe.output());
                    }
                    long yield = layout.recipe.yield();
                    long output = operations > Long.MAX_VALUE / yield ? Long.MAX_VALUE : operations * yield;
                    next.merge(layout.recipe.output(), output, WholeOrderSolver::saturatedAdd);
                }
            }
            capacities.add(next);
            byHeight.add(layouts);
            bounds.addLayer(layouts);
            previousHeight.clear();
            previousHeight.addAll(thisHeight);
        }
        return true;
    }

    private static long saturatedAdd(long a, long b) { return a > Long.MAX_VALUE - b ? Long.MAX_VALUE : a + b; }

    private static long room(Map<String, Long> upper, Map<String, Long> used, String item) {
        return upper.getOrDefault(item, 0L) - used.getOrDefault(item, 0L);
    }

    private static long possible(BatchLayout layout, Map<String, Long> upper, Map<String, Long> used) {
        long limit = Long.MAX_VALUE;
        for (Group group : layout.groups) {
            long sum = 0;
            for (String item : group.choices()) sum = saturatedAdd(sum, room(upper, used, item));
            limit = Math.min(limit, sum / group.slots().size());
        }
        return limit;
    }

    private static Map<String, Long> change(Map<String, Long> original, String item, long delta) {
        Map<String, Long> copy = new TreeMap<>(original);
        if (copy.merge(item, delta, Math::addExact) == 0) copy.remove(item);
        return copy;
    }

    private void expand(Stage stage, Path path) {
        if (best != null && bounds.estimate(stage.level, stage.due, stage.earlier, path.crafts)
                .compare(best.score(), request.policy()) >= 0) return;
        if (stage.due.isEmpty()) {
            if (stage.earlier.isEmpty()) {
                chooseSources(Map.of(), path);
            } else {
                pending.push(() -> expand(new Stage(stage.level - 1, stage.earlier, Map.of(), 0), path));
            }
            return;
        }
        if (stage.level == 0) {
            chooseSources(stage.due, path);
            return;
        }
        Long prior = cheapestPrefix.get(stage);
        if (prior != null && prior <= path.crafts) return;
        if (prior != null || cheapestPrefix.size() < MEMO_ENTRIES) cheapestPrefix.put(stage, path.crafts);

        String item = stage.due.keySet().iterator().next();
        long units = stage.due.get(item);
        if (units > capacities.get(stage.level).getOrDefault(item, 0L)) return;
        List<BatchLayout> alternatives = recipes.getOrDefault(item, List.of());
        Map<String, Long> previous = capacities.get(stage.level - 1);
        if (stage.recipeIndex == alternatives.size()) {
            if (units > room(previous, stage.earlier, item)) return;
            Stage deferred = new Stage(stage.level, change(stage.due, item, -units), change(stage.earlier, item, units), 0);
            pending.push(() -> expand(deferred, path));
            return;
        }

        BatchLayout layout = alternatives.get(stage.recipeIndex);
        // 把每次制作放在其最深输入之后的第一层即可。单步「原木制板」不必枚举把同一批制板推迟几层。
        if (!byHeight.get(stage.level).contains(layout)) {
            Stage skip = new Stage(stage.level, stage.due, stage.earlier, stage.recipeIndex + 1);
            pending.push(() -> expand(skip, path));
            return;
        }
        int yield = layout.recipe.yield();
        long max = Math.min(Math.ceilDiv(units, yield), possible(layout, previous, stage.earlier));
        long min = 0;
        if (stage.recipeIndex + 1 == alternatives.size()) {
            min = Math.ceilDiv(Math.max(0, units - room(previous, stage.earlier, item)), yield);
        }
        // 不需要额外做一整次无消费者的制作。部分用现货、混用其他配方、末次向上取整都仍在区间内。
        choices(min, max, count -> {
            long supplied = Math.min(units, Math.multiplyExact(count, yield));
            int nextRecipe = supplied == units ? 0 : stage.recipeIndex + 1;
            Stage next = new Stage(stage.level, change(stage.due, item, -supplied), stage.earlier, nextRecipe);
            if (count == 0) expand(next, path);
            else bindGroup(layout, count, 0, List.of(), next, path);
        });
    }

    private void bindGroup(BatchLayout layout, long operations, int index, List<List<Share>> assigned, Stage stage, Path path) {
        if (index == layout.groups.size()) {
            Path production = new Path(Math.addExact(path.crafts, operations), new History(layout.bind(operations, assigned), path.history));
            pending.push(() -> expand(stage, production));
            return;
        }
        Group group = layout.groups.get(index);
        long units = Math.multiplyExact(operations, group.slots().size());
        distribute(layout, operations, index, assigned, stage, path, 0, units, List.of());
    }

    private void distribute(BatchLayout layout, long operations, int groupIndex, List<List<Share>> assigned,
                            Stage stage, Path path, int index, long units, List<Share> shares) {
        if (units == 0) {
            List<List<Share>> filled = new ArrayList<>(assigned);
            filled.add(shares);
            bindGroup(layout, operations, groupIndex + 1, filled, stage, path);
            return;
        }
        List<String> items = layout.groups.get(groupIndex).choices();
        Map<String, Long> upper = capacities.get(stage.level - 1);
        while (index < items.size() && room(upper, stage.earlier, items.get(index)) == 0) index++;
        if (index == items.size()) return;
        String item = items.get(index);
        int next = index + 1;
        distributeUnits(items, index, units, stage, count -> {
            List<Share> allocated = shares;
            Stage updated = stage;
            if (count > 0) {
                allocated = new ArrayList<>(shares);
                allocated.add(new Share(item, count));
                updated = new Stage(stage.level, stage.due, change(stage.earlier, item, count), stage.recipeIndex);
            }
            distribute(layout, operations, groupIndex, assigned, updated, path, next, units - count, allocated);
        });
    }

    /** 先给更便宜的变种留量，同价时先试均分。估价只影响顺序，不能排除有专用格或原料争用的其他解。 */
    private void distributeUnits(List<String> items, int index, long units, Stage stage, LongConsumer visit) {
        int layer = stage.level - 1;
        Map<String, Long> upper = capacities.get(layer);
        String item = items.get(index);
        Score price = bounds.unitCost(layer, item);
        long others = 0;
        long cheaper = 0;
        int peers = 1;
        for (int i = index + 1; i < items.size(); i++) {
            String alternative = items.get(i);
            long available = room(upper, stage.earlier, alternative);
            if (available <= 0) continue;
            others = saturatedAdd(others, available);
            int order = bounds.unitCost(layer, alternative).compare(price, request.policy());
            if (order < 0) cheaper = saturatedAdd(cheaper, available);
            else if (order == 0) peers++;
        }
        long min = Math.max(0, units - others);
        long max = Math.min(units, room(upper, stage.earlier, item));
        if (min > max) return;
        long first = Math.clamp(Math.ceilDiv(units - cheaper, peers), min, max);
        if (first > min) choices(min, first - 1, visit);
        if (first < max) choices(first + 1, max, visit);
        pending.push(() -> visit.accept(first));
    }

    private void chooseSources(Map<String, Long> needs, Path path) {
        long pressure = 0;
        long protectedUnits = 0;
        long repeatedPairs = 0;
        for (Map.Entry<String, Long> entry : needs.entrySet()) {
            String item = entry.getKey();
            long units = entry.getValue();
            long usable = capacities.getFirst().getOrDefault(item, 0L);
            if (units > usable) return;
            pressure = Math.addExact(pressure, Math.multiplyExact(units, SupplySolver.unitPressure(usable)));
            if (request.preferKeeping().contains(item)) protectedUnits = Math.addExact(protectedUnits, units);
            if (variants.contains(item)) repeatedPairs = saturatedAdd(repeatedPairs, Score.countPairs(units));
        }
        withdraw(needs, 0, Set.of(), new Score(protectedUnits, pressure, path.crafts, repeatedPairs), path.history);
    }

    private void withdraw(Map<String, Long> needs, int index, Set<String> visited, Score score, History history) {
        if (best != null) {
            if (score.compare(best.score(), request.policy()) >= 0) return;
            long operations = saturatedAdd(score.operations(), minimumVisitCost(needs, index, visited));
            if (score.withOperations(operations).compare(best.score(), request.policy()) >= 0) return;
        }
        if (needs.isEmpty()) {
            List<Action> actions = new ArrayList<>();
            for (History node = history; node != null; node = node.later) actions.addAll(node.actions);
            best = new Plan(actions, surplus(actions), score, request.mode());
            if (expired != null) retainCandidate();
            return;
        }
        String item = needs.keySet().iterator().next();
        long units = needs.get(item);
        List<Integer> supply = sources.get(item);
        if (index == supply.size()) return;
        int sourceIndex = supply.get(index);
        Source source = request.stock().get(sourceIndex);
        // 每箱只在首次访问计费。在任一最优的已访问箱集合内，同物品在较早货源尽量取足只会减少访问。
        if (units > laterSourceUnits[sourceIndex] + source.count()) return;
        if (units <= laterSourceUnits[sourceIndex] && source.visitCost() > 0 && !visited.contains(source.box())) {
            pending.push(() -> withdraw(needs, index + 1, visited, score, history));
        }
        int count = (int) Math.min(units, source.count());
        if (count == 0) return;
        Set<String> opened = visited;
        Score cost = score;
        if (!visited.contains(source.box())) {
            opened = new HashSet<>(visited);
            opened.add(source.box());
            cost = score.withOperations(Math.addExact(score.operations(), source.visitCost()));
        }
        Set<String> nextVisited = opened;
        Score nextScore = cost;
        History taken = new History(List.of(new Take(sourceIndex, item, count)), history);
        pending.push(() -> withdraw(change(needs, item, -count), count == units ? 0 : index + 1, nextVisited, nextScore, taken));
    }

    /** 不同试算的 best 只在本次交付量内可比。跨试算先比清单优先级，再比同一交付量的成本。 */
    private void retainCandidate() {
        if (incumbent != null) {
            int order = 0;
            for (String item : wanted.keySet()) {
                order = Long.compare(delivery.getOrDefault(item, 0L), incumbent.units().getOrDefault(item, 0L));
                if (order != 0) break;
            }
            if (order < 0 || order == 0 && best.score().compare(incumbent.result().plan().score(), request.policy()) >= 0) return;
        }
        incumbent = new Delivery(new Result(Status.FEASIBLE_LIMIT, best, explored, List.of()), delivery, !delivery.equals(wanted));
        if (publish != null) publish.accept(incumbent);
    }

    /** 每种材料先用满已访问箱和免费来源。余量至少需要若干个最大箱，按最低访问费计价只会低估。 */
    private long minimumVisitCost(Map<String, Long> needs, int firstIndex, Set<String> visited) {
        long separate = 0;
        long shared = 0;
        int start = firstIndex;
        for (Map.Entry<String, Long> need : needs.entrySet()) {
            long left = need.getValue();
            List<Integer> rows = sources.get(need.getKey());
            for (int i = start; i < rows.size() && left > 0; i++) {
                Source row = request.stock().get(rows.get(i));
                if (row.visitCost() == 0 || visited.contains(row.box())) left -= row.count();
            }
            start = 0;
            if (left <= 0) continue;
            BoxBound bound = boxBounds.get(need.getKey());
            if (bound.largest == 0) return Long.MAX_VALUE;
            long visits = Math.ceilDiv(left, bound.largest);
            long cost = visits > Long.MAX_VALUE / bound.cheapest ? Long.MAX_VALUE : visits * bound.cheapest;
            // 专用箱之间可以相加；混合箱可能一次满足多种材料，取最大值才能避免重复收费。
            if (bound.exclusive) separate = saturatedAdd(separate, cost);
            else shared = Math.max(shared, cost);
        }
        return saturatedAdd(separate, shared);
    }

    private Map<String, Long> surplus(List<Action> actions) {
        Map<String, Long> ledger = new HashMap<>();
        for (Action action : actions) {
            if (action instanceof Take take) ledger.merge(take.item(), (long) take.count(), Math::addExact);
            else if (action instanceof Make make) {
                for (String item : make.grid()) {
                    if (!item.isEmpty() && ledger.merge(item, -(long) make.operations(), Math::addExact) < 0)
                        throw new IllegalStateException("制作前原料不足: " + item);
                }
                ledger.merge(make.recipe().output(), (long) make.operations() * make.recipe().yield(), Math::addExact);
            }
        }
        for (Map.Entry<String, Long> goal : delivery.entrySet()) {
            if (ledger.merge(goal.getKey(), -goal.getValue(), Math::addExact) < 0) throw new IllegalStateException("未完成承诺的交付量");
        }
        ledger.values().removeIf(count -> count == 0);
        return ledger;
    }

    /** 区间可达整型数量级。栈上只挂下一个选择，用户取消时也无需展开剩余兄弟分支。 */
    private void choices(long min, long max, LongConsumer visit) {
        if (min > max) return;
        pending.push(new Runnable() {
            long next = max;
            @Override public void run() {
                long current = next--;
                if (current > min) pending.push(this);
                visit.accept(current);
            }
        });
    }
}
