package com.alonediamond.playercontrolpp.feature.automaterial.shulker;

import com.alonediamond.playercontrolpp.interaction.BlockInteraction;
import com.alonediamond.playercontrolpp.render.BoxStyle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;

import java.util.List;
import java.util.UUID;

public final class RecoveryRegression {
    private int checks;

    public static int run() {
        RecoveryRegression test = new RecoveryRegression();
        test.checkContents();
        test.checkClaimAndPathTiming();
        test.checkClicksAndStyle();
        return test.checks;
    }

    private void checkContents() {
        ItemStack box = new ItemStack(Items.SHULKER_BOX);
        ItemStack shell = ShulkerRecovery.shell(box);
        check(ShulkerRecovery.matches(box, shell, List.of()), "空盒可拾回");
        List<ItemStack> expected = List.of(new ItemStack(Items.STONE, 19), new ItemStack(Items.DIRT, 2));
        box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(expected));
        check(ShulkerRecovery.matches(box, shell, expected), "放置后盒内物品与关菜单时一致");
        check(!ShulkerRecovery.matches(box, shell, List.of()), "同色盒但内容不同不跟随");
        check(!ShulkerRecovery.matches(box, shell, List.of(new ItemStack(Items.STONE, 18), expected.getLast())),
                "同种材料数目不同也拒绝");
        box.set(DataComponents.CUSTOM_NAME, Component.literal("private"));
        check(!ShulkerRecovery.matches(box, shell, expected), "同色同内容但名字不同不能认领");
        check(ShulkerRecovery.matches(box, ShulkerRecovery.shell(box), expected), "保留相同命名的盒子身份");
    }

    private void checkClaimAndPathTiming() {
        ShulkerRecovery.DropClaim claim = new ShulkerRecovery.DropClaim();
        UUID old = new UUID(0, 1);
        UUID first = new UUID(0, 2);
        claim.existing.add(old);
        check(claim.searching(30) && !claim.searching(31), "第 30 tick 仍可认领，之后停止查找");
        check(!claim.consider(old) && claim.consider(first), "忽略开挖前已存在的掉落物");
        check(!claim.consider(new UUID(0, 3)) && !claim.consider(first), "两个新匹配出现后不再猜测归属");
        claim.reset();
        check(claim.searching(1) && claim.consider(old), "新一轮重新记录现场");
        BlockPos target = BlockPos.ZERO;
        check(!ShulkerRecovery.shouldRepath(9, 0, null, target)
                && ShulkerRecovery.shouldRepath(10, 0, null, target), "拾取等待满 10 tick 才跟随");
        check(!ShulkerRecovery.shouldRepath(15, 10, target, target.east())
                && ShulkerRecovery.shouldRepath(16, 10, target, target.east()), "重新寻路间隔至少 6 tick");
        check(!ShulkerRecovery.shouldRepath(17, 10, target, target), "目标没动时不重复提交");
    }

    private void checkClicksAndStyle() {
        BlockInteraction.recordUse(BlockPos.ZERO);
        check(BlockInteraction.lastUseWas(BlockPos.ZERO), "记录实际发出的右键");
        BlockInteraction.recordUse(BlockPos.ZERO.north());
        check(!BlockInteraction.lastUseWas(BlockPos.ZERO), "开箱等待期间改点其他箱子会中止");
        BoxStyle style = BoxStyle.of(0x01FF0080, 45, true);
        check(style.red() == 1 && style.green() == 0 && style.blue() == 128 / 255.0F
                && style.alpha() == .45F && style.throughWalls(), "颜色、独立不透明度和透视设置");
    }

    private void check(boolean success, String scenario) {
        if (!success) throw new AssertionError(scenario);
        checks++;
    }
}
