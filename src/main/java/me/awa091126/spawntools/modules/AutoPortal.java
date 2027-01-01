package me.awa091126.spawntools.modules;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import me.awa091126.spawntools.SpawnToolsPlugin;
import me.matl114.events.Event;
import me.matl114.events.Listener;
import me.matl114.events.RenderListener;
import me.matl114.events.impl.Render3D;
import me.matl114.hacks.InteractionTasks;
import me.matl114.hacks.api.BaseModule;
import me.matl114.hacks.api.ModulePath;
import me.matl114.hacks.modules.inv.InvExtra;
import me.matl114.hacks.modules.task.DisablerManager;
import me.matl114.hacks.utils.RaycastUtils;
import me.matl114.hacks.utils.RenderUtils;
import me.matl114.hacks.utils.config.WrapRGBA;
import me.matl114.hacks.utils.enums.GhostHandMode;
import me.matl114.hacks.utils.enums.LegalInteractMode;
import me.matl114.managers.Configs;
import me.matl114.managers.config.EnumRef;
import me.matl114.managers.config.FlagRef;
import me.matl114.managers.config.IntRef;
import me.matl114.managers.config.KeyBindRef;
import me.matl114.managers.config.NBTRef;
import me.matl114.managers.input.MultiKeyBind;
import me.matl114.utils.InventoryUtils;
import me.matl114.utils.collections.IndexEntry;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.TextColor;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class AutoPortal extends BaseModule {
    private final List<BlockPos> portalBlocks = new ArrayList<>();
    private final List<LightTarget> lightTargets = new ArrayList<>();
    private boolean lightOnNextTick;
    private int delay;
    private int index;

    private final ModulePath autoPortal = makePath(SpawnToolsPlugin.AUTOPORTAL_CONFIG, "autoportal");
    private final ModulePath positionPath = autoPortal.add("position");
    private final ModulePath sizePath = autoPortal.add("size");
    private final ModulePath renderPath = autoPortal.add("render");

    public final FlagRef enable = flagBuilder(autoPortal.addEnable()).build();
    public final KeyBindRef hotkey = moduleEntry(autoPortal.addHotkey(), new MultiKeyBind(), autoPortal.addEnable())
            .build();
    public final EnumRef<GhostHandMode> ghostHand = builder(autoPortal.add("ghost-hand-mode"), GhostHandMode.class)
            .defaultValue(GhostHandMode.MIXED)
            .build();
    public final EnumRef<LegalInteractMode> legalMode = builder(
            autoPortal.add("legal-targeting"), LegalInteractMode.class)
            .defaultValue(LegalInteractMode.DELAY_MOVEMENT)
            .build();
    public final IntRef placeDelay = intBuilder(autoPortal.add("place-delay"))
            .defaultValue(1)
            .validator(Configs.intRange(1, 20))
            .build();
    public final IntRef blocksPerTick = intBuilder(autoPortal.add("blocks-per-tick"))
            .defaultValue(1)
            .validator(Configs.intRange(1, 5))
            .build();
    public final FlagRef light = flagBuilder(autoPortal.add("light"), true).build();

    public final IntRef leftRight = intBuilder(positionPath.add("left-right"))
            .defaultValue(-1)
            .validator(Configs.intRange(-16, 16))
            .build();
    public final IntRef frontBack = intBuilder(positionPath.add("front-back"))
            .defaultValue(2)
            .validator(Configs.intRange(-16, 16))
            .build();
    public final IntRef upDown = intBuilder(positionPath.add("up-down"))
            .defaultValue(0)
            .validator(Configs.intRange(-16, 16))
            .build();
    public final IntRef width = intBuilder(sizePath.add("width"))
            .defaultValue(2)
            .validator(Configs.intRange(2, 21))
            .build();
    public final IntRef height = intBuilder(sizePath.add("height"))
            .defaultValue(3)
            .validator(Configs.intRange(3, 21))
            .build();

    public final FlagRef render = flagBuilder(renderPath.addEnable(), true)
            .build();
    public final EnumRef<ShapeMode> shapeMode = builder(renderPath.add("shape-mode"), ShapeMode.class)
            .defaultValue(ShapeMode.BOTH)
            .show(render::get)
            .build();
    public final NBTRef<WrapRGBA> sideColor = builder(renderPath.add("side-color"), WrapRGBA.class)
            .defaultValue(new WrapRGBA(TextColor.fromRgb(0x6464FF), 10))
            .show(render::get)
            .build();
    public final NBTRef<WrapRGBA> lineColor = builder(renderPath.add("line-color"), WrapRGBA.class)
            .defaultValue(new WrapRGBA(TextColor.fromRgb(0x6464FF), 255))
            .show(render::get)
            .build();

    public AutoPortal() {
        super("AutoPortal");
        bindFlag(enable);
    }

    @Override
    public void registerAll() {
        super.registerAll();
        registerListener(Listener.getPreHandleInputEvents(), this::onPreInput);
        registerListener(RenderListener.getRender3DEvent(), this::onRender3D);
    }

    @Override
    public void onEnableModule() {
        super.onEnableModule();
        if (mc.player == null || mc.level == null) return;
        portalBlocks.clear();
        lightTargets.clear();
        lightOnNextTick = false;
        index = 0;
        delay = 0;

        Direction forward = mc.player.getDirection();
        Direction right = forward.getClockWise();

        // 传送门左下角
        BlockPos base =  mc.player.blockPosition()
                .relative(forward, frontBack.get())
                .relative(right, leftRight.get())
                .above(upDown.get());

        int portalWidth = width.get();
        int portalHeight = height.get();
        List<BlockPos> checkPositions = new ArrayList<>();
        // 下边
        for (int x = 1; x <= portalWidth; x++) {
            BlockPos bottomPos = base.relative(right, x);
            checkPositions.add(bottomPos);
            lightTargets.add(new LightTarget(bottomPos.above(), bottomPos, Direction.UP));
        }
        // 右边
        Direction rightInward = right.getOpposite();
        for (int y = 1; y <= portalHeight; y++) {
            BlockPos rightPos = base.relative(right, portalWidth + 1).above(y);
            checkPositions.add(rightPos);
            lightTargets.add(new LightTarget(rightPos.relative(rightInward), rightPos, rightInward));
        }
        // 上边
        for (int x = 1; x <= portalWidth; x++) {
            BlockPos topPos = base.relative(right, x).above(portalHeight + 1);
            checkPositions.add(topPos);
            lightTargets.add(new LightTarget(topPos.below(), topPos, Direction.DOWN));
        }
        // 左边
        for (int y = 1; y <= portalHeight; y++) {
            BlockPos leftPos = base.relative(right, 0).above(y);
            checkPositions.add(leftPos);
            lightTargets.add(new LightTarget(leftPos.relative(right), leftPos, right));
        }

        if (checkPositions.stream().anyMatch(pos ->
                !(mc.level.getBlockState(pos).getBlock().asItem() == Items.OBSIDIAN)
                && !mc.level.getBlockState(pos).canBeReplaced())
        ) {
            logI18N("message.module.autoportal.obstructed");
            portalBlocks.clear();
            portalBlocks.addAll(checkPositions);
            index = checkPositions.size();
            return;
        }

        int obsidianCheck = 0;
        for (BlockPos checkPos : checkPositions) {
            if (mc.level.getBlockState(checkPos).getBlock().asItem() == Items.OBSIDIAN) {
                obsidianCheck++;
            }
        }
        if (obsidianCheck >= checkPositions.size()) {
            logI18N("message.module.autoportal.already-exists");
            enable.set(false);
            return;
        }

        portalBlocks.addAll(checkPositions);
        portalBlocks.removeIf(pos -> mc.level.getBlockState(pos).getBlock().asItem() == Items.OBSIDIAN);
        int obsidianCount = 0;
        for (int i = 0; i < InventoryUtils.getPlayerInvSize(); i++) {
            ItemStack stack = mc.player.getInventory().getItem(i);
            if (stack.getItem() == Items.OBSIDIAN) {
                obsidianCount += stack.getCount();
            }
        }
        if (obsidianCount < portalBlocks.size()) {
            logI18N("message.module.autoportal.not-enough-obsidian", portalBlocks.size());
            enable.set(false);
        }
    }

    @Override
    public void onDisableModule() {
        super.onDisableModule();
        portalBlocks.clear();
        lightTargets.clear();
        lightOnNextTick = false;
        index = 0;
        delay = 0;
    }

    private void onPreInput() {
        if (!enable.get() || mc.player == null || mc.level == null) return;
        if (lightOnNextTick) {
            lightPortal();
            enable.set(false);
            return;
        }

        if (++delay < placeDelay.get()) return;
        delay = 0;
        // 排序
        portalBlocks.subList(index, portalBlocks.size())
                .sort(Comparator.comparingDouble(pos -> Vec3.atCenterOf(pos).distanceToSqr(mc.player.getEyePosition())));

        int placementLimit = DisablerManager.INSTANCE.isMultiRotPlaceCheckDisabled(legalMode.get().canMultiRotPlace())
                ? blocksPerTick.get()
                : 1;
        int startIndex = index;
        for (int i = 0; i < placementLimit && index < portalBlocks.size(); i++, index++) {
            if (!interaction(Items.OBSIDIAN, RaycastUtils.createRealHitResult(portalBlocks.get(index)))) return;
        }

        if (index >= portalBlocks.size()) {
            if (!light.get()) {
                enable.set(false);
                return;
            }
            if (startIndex < portalBlocks.size()) {
                lightOnNextTick = true;
            } else {
                enable.set(false);
            }
        }
    }

    private void lightPortal() {
        if (lightTargets.isEmpty()) return;
        Vec3 eye = mc.player.getEyePosition();
        lightTargets.sort(Comparator
                .comparingDouble((LightTarget target) ->
                        Vec3.atCenterOf(target.supportPos()).relative(target.face(), 0.5).distanceToSqr(eye))
                .thenComparingDouble(target ->
                        Vec3.atCenterOf(target.firePos()).distanceToSqr(eye)));
        LightTarget nearest = lightTargets.getFirst();

        interaction(Items.FLINT_AND_STEEL, new BlockHitResult(
                Vec3.atCenterOf(nearest.supportPos()).relative(nearest.face(), 0.5),
                nearest.face(),
                nearest.supportPos(),
                false));
    }

    private boolean interaction(Item item, BlockHitResult hitResult) {
        if (!mc.player.isWithinBlockInteractionRange(hitResult.getBlockPos(), 0.0)) return false;
        if (!InteractionTasks.canHandleInteract(legalMode.get(), hitResult)) return false;

        IndexEntry<ItemStack> entry = InventoryUtils.findPlayerItem(
                stack -> stack.getItem() == item, false, false);
        if (entry == null) {
            logI18N("message.module.autoportal.no-item", item.getName(new ItemStack(item)));
            enable.set(false);
            return false;
        }
        Runnable callback = InvExtra.INSTANCE.swapItemToHand(entry.index(), false, ghostHand.get());
        if (callback == null) return false;

        try {
            return InteractionTasks.handlePlaceMode(legalMode.get(), hitResult, InteractionHand.MAIN_HAND, true)
                    .isFinished();
        } finally {
            InteractionTasks.finishInteractGhostHand(legalMode.get(), callback);
        }
    }

    private void onRender3D(Event<Render3D> event) {
        if (portalBlocks.isEmpty() || !enable.get() || !render.get() || mc.level == null) return;
        PoseStack stack = event.context().stack();
        RenderUtils.startDrawVirtual(stack);
        try {
            ShapeMode mode = shapeMode.get();
            WrapRGBA side = sideColor.get();
            WrapRGBA line = lineColor.get();
            for (int i = index; i < portalBlocks.size(); i++) {
                drawBox(stack, portalBlocks.get(i), mode, side, line);
            }
        } finally {
            RenderUtils.stopDrawVirtual(stack);
        }
    }

    private static void drawBox(PoseStack stack, BlockPos pos, ShapeMode mode, WrapRGBA side, WrapRGBA line) {
        Vec3 min = new Vec3(pos.getX(), pos.getY(), pos.getZ());
        Vec3 max = min.add(1, 1, 1);
        if (mode != ShapeMode.LINE) {
            RenderUtils.drawSolidBox(stack, min, max, toAwtColor(side));
        }
        if (mode != ShapeMode.SIDE) {
            RenderUtils.drawOutlinedBox(stack, min, max, toAwtColor(line));
        }
    }

    private static Color toAwtColor(WrapRGBA color) {
        return new Color(color.color(), true);
    }

    private record LightTarget(BlockPos firePos, BlockPos supportPos, Direction face) {}

}
