package com.alonediamond.playercontrolpp.integration;

import com.alonediamond.playercontrolpp.config.choice.BuildMatchMode;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import java.util.function.BiPredicate;

import java.util.List;

/**
 * Baritone 联动的默认实现（stub）。真正的方法体在
 * {@code mixin/compat/baritone/BaritoneIntegrationImpl} 里，机制同 {@link LitematicaIntegration}。
 */
public class BaritoneIntegration {

    private static final BaritoneIntegration INSTANCE = new BaritoneIntegration();

    private BaritoneIntegration() {}

    public static BaritoneIntegration getInstance() { return INSTANCE; }

    /** Mixin 注入成功时覆写为 {@code true}；未注入即联动未生效。 */
    public boolean isLoaded() { return false; }

    /** 只在受本模组管理的任务中覆盖第三方选项。 */
    public boolean protectGatherPath() { return false; }

    public boolean configureBuilder(BuildMatchMode mode) { return false; }

    /** 让 Baritone 开始寻路到指定方块坐标。 */
    public void pathTo(BlockPos target) {}

    /** 走到掉落物所在格。调用方在抵达、中断或超时时取消目标并结束回收保护。 */
    public boolean walkToRecoveryPosition(BlockPos target) { return false; }

    /** 取消所有正在进行的 Baritone 寻路与自定义目标。 */
    public boolean cancelPathing() { return false; }

    /** 查询 Baritone 当前是否在寻路。 */
    public boolean isPathing() { return false; }

    /** @return BuilderProcess 当前是否活动（即有 #litematica 建造在跑）。 */
    public boolean isBuilderActive() { return false; }

    /** @return BuilderProcess 当前是否处于暂停（缺料 / 寻路失败 / 目标是液体 / ……）。 */
    public boolean isBuilderPaused() { return false; }

    /** 通过 BuilderProcess 启动一次 Litematica 蓝图建造，等价于输入 {@code #litematica}。 */
    public boolean startLitematicaBuild(int schematicIndex) { return false; }

    /** 从投影世界截取指定 Y 层，建造目标严格限于这一层的已启用子区域。 */
    public boolean startLitematicaLayerBuild(int schematicIndex, int worldY, BiPredicate<BlockPos, BlockState> include) { return false; }

    /** 只读第三方缓存；区段快照、后台搜索和生命周期由本模组自己管理。 */
    public List<BlockPos> cachedMiningPositions(String blockId, BlockPos origin, int radius) { return List.of(); }

    /** 清掉 BuilderProcess 的暂停标志，与 Baritone 的 {@code resume} 命令等效。 */
    public boolean resumeBuilder() { return false; }

    /** @return Baritone 的 {@code allowInventory} 设置值，默认 {@code false}。 */
    public boolean allowsInventory() { return false; }

    /**
     * 让 Baritone 搜索并挖掘指定方块，等价于 {@code #mine}。
     *
     * <p>Baritone 自己负责找方块、走过去、换合适的工具；挖够 {@code quantity} 个掉落物、
     * 或者无路可走 / 已无已知位置时会自行结束，用 {@link #isMining()} 观察即可。
     *
     * @param blockId  方块注册名，如 {@code minecraft:iron_ore}
     * @param quantity 想要多少个掉落物；0 表示不限
     */
    public void mine(String blockId, int quantity) {}

    /** @return Baritone 的挖掘进程当前是否活动。 */
    public boolean isMining() { return false; }

    /** 取消正在进行的挖掘（不影响其它进程）。 */
    public void cancelMining() {}
}
