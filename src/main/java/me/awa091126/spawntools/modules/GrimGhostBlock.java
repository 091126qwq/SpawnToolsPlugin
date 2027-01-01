package me.awa091126.spawntools.modules;

import me.awa091126.spawntools.SpawnToolsPlugin;
import me.matl114.events.Listener;
import me.matl114.hacks.InteractionTasks;
import me.matl114.hacks.MovTasks;
import me.matl114.hacks.api.BaseModule;
import me.matl114.hacks.api.ModulePath;
import me.matl114.hacks.modules.inv.InvExtra;
import me.matl114.hacks.utils.InteractUtils;
import me.matl114.hacks.utils.enums.GhostHandMode;
import me.matl114.hacks.utils.enums.LegalInteractMode;
import me.matl114.managers.Configs;
import me.matl114.managers.config.FlagRef;
import me.matl114.managers.config.IntRef;
import me.matl114.managers.config.KeyBindRef;
import me.matl114.managers.input.MultiKeyBind;
import me.matl114.utils.collections.FlagEntry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

import java.util.HashSet;
import java.util.Set;

public class GrimGhostBlock extends BaseModule {
    public GrimGhostBlock() {
        super("GrimGhostBlock");
        bindFlag(enable);
    }

    private final ModulePath grimGhostBlock =
            makePath(SpawnToolsPlugin.GRIMGHOSTBLOCK_CONFIG, "grimGhostBlock");
    public final FlagRef enable = flagBuilder(grimGhostBlock.addEnable()).build();
    public final KeyBindRef hotkey = moduleEntry(grimGhostBlock.addHotkey(), new MultiKeyBind(), grimGhostBlock.addEnable())
            .build();
    public final IntRef delay = intBuilder(grimGhostBlock.add("delay"))
            .defaultValue(1)
            .validator(Configs.INT_POSITIVE)
            .build();

    @Override
    public void registerAll() {
        super.registerAll();
        registerListener(Listener.getPreHandleInputEvents(), this::onPreInput);
    }

    @Override
    public void onDisableModule() {
        super.onDisableModule();
        delayTick = 0;
    }

    private int delayTick = 0;

    private void onPreInput() {
        if (!enable.get() || mc.player == null || mc.level == null || ++delayTick < delay.get()) return;
        if (!mc.player.isSprinting()) return;

        BlockPos target = mc.player.blockPosition().below();
        BlockState state = mc.level.getBlockState(target);
        if (!state.isAir() && !state.canBeReplaced()) return;

        int slot = findBlock();
        if (slot == -1) return;

        FlagEntry<BlockHitResult> supporting = InteractionTasks.getPlaceSupportingResult(
                mc.player.position(),
                target,
                mc.player.getDirection(),
                true,
                false);
        if (!InteractUtils.canInteractAndPlace(mc.player, supporting)) return;
        BlockHitResult hit = supporting.val();
        if (hit == null) return;

        Runnable restore = InvExtra.INSTANCE.swapItemToHand(slot, false, GhostHandMode.MIXED);
        if (restore == null) return;

        delayTick = 0;
        try {
            InteractionTasks.handlePlaceMode(LegalInteractMode.DELAY_MOVEMENT, hit, InteractionHand.MAIN_HAND, false);
        } finally {
            InteractionTasks.finishInteractGhostHand(LegalInteractMode.DELAY_MOVEMENT, () -> {
                MovTasks.getMovExtra().sendPacketsForInventoryAction();
                restore.run();
            });
        }
    }

    // from Scaffold.java
    private final Set<Item> availableItemBlocks = new HashSet<>();
    private int findBlock() {
        if (availableItemBlocks.isEmpty()) {
            for (var item : BuiltInRegistries.ITEM) {
                if (item instanceof BlockItem blockItem
                        && !blockItem.getBlock().defaultBlockState().isAir()
                        && blockItem
                                .getBlock()
                                .defaultBlockState()
                                .isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO)) {
                    availableItemBlocks.add(blockItem);
                }
            }
        }

        for (int slot = 9; slot < 36; slot++) {
            ItemStack stack = mc.player.getInventory().getItem(slot);
            if (!stack.isEmpty() && availableItemBlocks.contains(stack.getItem())) return slot;
        }
        return -1;
    }
}
