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
import me.matl114.hacks.modules.interact.InteractExtra;
import me.matl114.hacks.modules.inv.InvExtra;
import me.matl114.hacks.modules.task.DisablerManager;
import me.matl114.hacks.utils.InteractUtils;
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
import me.matl114.utils.collections.FlagEntry;
import me.matl114.utils.collections.IndexEntry;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.text.TextColor;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

public final class AutoPortal extends BaseModule {

    private final List<BlockPos> waitingForBreak = new ArrayList<>();
    private final List<BlockPos> portalBlocks = new ArrayList<>();
    private final List<LightTarget> lightTargets = new ArrayList<>();
    private boolean waitingForLight;
    private boolean lightWarned;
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
        if (mc.player == null || mc.world == null) return;
        portalBlocks.clear();
        lightTargets.clear();
        waitingForBreak.clear();
        waitingForLight = false;
        lightWarned = false;
        index = 0;
        delay = 0;

        Direction forward = mc.player.getHorizontalFacing();
        Direction right = forward.rotateYClockwise();

        BlockPos standingPos = mc.player.getBlockPos();
        BlockPos blockBelow = standingPos.down();
        double blockHeight = mc.world
                .getBlockState(blockBelow)
                .getCollisionShape(mc.world, blockBelow)
                .getMax(Direction.Axis.Y);
        if (blockHeight < 1.0) {
            standingPos = standingPos.up();
        }

        // 传送门左下角
        BlockPos base = standingPos
                .offset(forward, frontBack.get())
                .offset(right, leftRight.get())
                .up(upDown.get());

        int portalWidth = width.get();
        int portalHeight = height.get();
        List<BlockPos> checkPositions = new ArrayList<>();
        // 下边
        for (int x = 1; x <= portalWidth; x++) {
            BlockPos bottomPos = base.offset(right, x);
            checkPositions.add(bottomPos);
            lightTargets.add(new LightTarget(bottomPos.up(), bottomPos, Direction.UP));
        }
        // 右边
        Direction rightInward = right.getOpposite();
        for (int y = 1; y <= portalHeight; y++) {
            BlockPos rightPos = base.offset(right, portalWidth + 1).up(y);
            checkPositions.add(rightPos);
            lightTargets.add(new LightTarget(rightPos.offset(rightInward), rightPos, rightInward));
        }
        // 上边
        for (int x = 1; x <= portalWidth; x++) {
            BlockPos topPos = base.offset(right, x).up(portalHeight + 1);
            checkPositions.add(topPos);
            lightTargets.add(new LightTarget(topPos.down(), topPos, Direction.DOWN));
        }
        // 左边
        for (int y = 1; y <= portalHeight; y++) {
            BlockPos leftPos = base.offset(right, 0).up(y);
            checkPositions.add(leftPos);
            lightTargets.add(new LightTarget(leftPos.offset(right), leftPos, right));
        }

        boolean obstructed = checkPositions.stream().anyMatch(pos -> !mc.world.getBlockState(pos).isReplaceable()
                && !(mc.world.getBlockState(pos).getBlock().asItem() == Items.OBSIDIAN));
        if (obstructed) {
            logI18N("message.module.autoportal.obstructed");
            portalBlocks.clear();
            portalBlocks.addAll(checkPositions);
            index = checkPositions.size();
            return;
        }

        int obsidianCheck = 0;
        for (BlockPos checkPos : checkPositions) {
            if (mc.world.getBlockState(checkPos).getBlock().asItem() == Items.OBSIDIAN) {
                obsidianCheck++;
            }
        }
        if (obsidianCheck >= checkPositions.size()) {
            logI18N("message.module.autoportal.already-exists");
            enable.set(false);
            return;
        }

        portalBlocks.addAll(checkPositions);
        portalBlocks.removeIf(pos -> mc.world.getBlockState(pos).getBlock().asItem() == Items.OBSIDIAN);
        int obsidianCount = 0;
        for (int i = 0; i < InventoryUtils.getPlayerInvSize(); i++) {
            ItemStack stack = mc.player.getInventory().getStack(i);
            if (stack.isOf(Items.OBSIDIAN)) {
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
        waitingForBreak.clear();
        waitingForLight = false;
        lightWarned = false;
        index = 0;
        delay = 0;
    }

    private void onPreInput() {
        if (!enable.get() || mc.player == null || mc.world == null) return;
        if (waitingForLight) {
            lightPortal();
            enable.set(false);
            return;
        }

        delay++;
        if (delay < placeDelay.get()) return;

        // 排序
        portalBlocks.subList(index, portalBlocks.size())
                .sort(Comparator.comparingDouble(pos -> pos.toCenterPos().squaredDistanceTo(mc.player.getEyePos())));

        int placementLimit = DisablerManager.INSTANCE.isMultiRotPlaceCheckDisabled(
                        legalMode.get().canMultiRotPlace())
                ? blocksPerTick.get()
                : 1;
        int startIndex = index;
        for (int i = 0; i < placementLimit && index < portalBlocks.size(); i++, index++) {
            BlockPos pos = portalBlocks.get(index);
            if (!mc.world.getBlockState(pos).isReplaceable()) {
                if (!waitingForBreak.contains(pos)
                        && mc.world.getBlockState(pos).getBlock().asItem() != Items.OBSIDIAN
                        && mc.interactionManager != null) {
                    mc.interactionManager.attackBlock(pos, Direction.UP);
                    mc.player.swingHand(Hand.MAIN_HAND);
                    waitingForBreak.add(pos);
                }
                return;
            }
            waitingForBreak.remove(pos);
            if (!placeBlock(pos)) return;
        }
        delay = 0;

        if (index >= portalBlocks.size()) {
            if (!light.get()) {
                enable.set(false);
                return;
            }
            if (startIndex < portalBlocks.size()) {
                waitingForLight = true;
            } else {
                enable.set(false);
            }
        }
    }

    private boolean placeBlock(BlockPos pos) {
        if (!InteractExtra.INSTANCE.isWithinInteractRange(mc.player.getEntityPos(), pos)) return false;
        IndexEntry<ItemStack> entry = InventoryUtils.findPlayerItem(
                stack -> stack.isOf(Items.OBSIDIAN), false, false);
        if (entry == null) {
            logI18N("message.module.autoportal.not-enough-obsidian", portalBlocks.size());
            enable.set(false);
            return false;
        }

        FlagEntry<BlockHitResult> hitResult = InteractionTasks.getPlaceSupportingResult(
                mc.player.getEntityPos(),
                pos,
                RaycastUtils.createRealHitResult(pos).getSide(),
                true,
                !legalMode.get().isLegal());
        if (hitResult == null) return false;

        if (!InteractionTasks.canHandleInteract(legalMode.get(), hitResult.val())
                ||!InteractUtils.canInteractAndPlace(mc.player, hitResult)) {
            return false;
        }
        Runnable callback = InvExtra.INSTANCE.swapItemToHand(entry.index(), false, ghostHand.get());
        if (callback == null) {
            return false;
        }
        try {
            return InteractionTasks.handlePlaceMode(
                    legalMode.get(), hitResult.val(), Hand.MAIN_HAND, true)
                    .isFinished();
        } finally {
            InteractionTasks.finishInteractGhostHand(legalMode.get(), callback);
        }
    }

    private void lightPortal() {
        if (mc.interactionManager == null) return;
        LightTarget target = findNearestLightTarget();
        if (target == null) return;
        if (!InteractExtra.INSTANCE.isWithinInteractRange(mc.player.getEntityPos(), target.supportPos())) return;

        BlockHitResult hit = new BlockHitResult(
                target.supportPos().toCenterPos().offset(target.face(), 0.5),
                target.face(),
                target.supportPos(),
                false);
        if (!InteractionTasks.canHandleInteract(legalMode.get(), hit)) return;

        IndexEntry<ItemStack> entry = InventoryUtils.findPlayerItem(
                stack -> stack.isOf(Items.FLINT_AND_STEEL), false, false);
        if (entry == null) {
            if (!lightWarned) {
                logI18N("message.module.autoportal.no-flint-and-steel");
                lightWarned = true;
            }
            return;
        }
        lightWarned = false;

        Runnable callback = InvExtra.INSTANCE.swapItemToHand(entry.index(), false, ghostHand.get());
        if (callback == null) return;

        try {
            InteractionTasks.handlePlaceMode(
                    legalMode.get(), hit, Hand.MAIN_HAND, true);
        } finally {
            InteractionTasks.finishInteractGhostHand(legalMode.get(), callback);
        }
    }

    private LightTarget findNearestLightTarget() {
        if (mc.player == null || lightTargets.isEmpty()) return null;

        Vec3d eye = mc.player.getEyePos();
        LightTarget nearest = null;
        double nearestFireDistance = Double.MAX_VALUE;
        double nearestClickDistance = Double.MAX_VALUE;
        for (LightTarget target : lightTargets) {
            double fireDistance = target.firePos().toCenterPos().squaredDistanceTo(eye);
            double clickDistance = target.supportPos()
                    .toCenterPos()
                    .offset(target.face(), 0.5)
                    .squaredDistanceTo(eye);
            if (fireDistance < nearestFireDistance - 1.0E-6
                    || (Math.abs(fireDistance - nearestFireDistance) <= 1.0E-6
                            && clickDistance < nearestClickDistance)) {
                nearestFireDistance = fireDistance;
                nearestClickDistance = clickDistance;
                nearest = target;
            }
        }
        return nearest;
    }

    private void onRender3D(Event<Render3D> event) {
        if (portalBlocks.isEmpty() || !enable.get() || !render.get() || mc.player == null || mc.world == null) return;
        MatrixStack stack = event.context().stack();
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

    private static void drawBox(MatrixStack stack, BlockPos pos, ShapeMode mode, WrapRGBA side, WrapRGBA line) {
        Vec3d min = new Vec3d(pos.getX(), pos.getY(), pos.getZ());
        Vec3d max = min.add(1, 1, 1);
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
