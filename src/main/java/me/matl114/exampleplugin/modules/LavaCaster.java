package me.matl114.exampleplugin.modules;

import java.awt.Color;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import me.matl114.events.Event;
import me.matl114.events.Listener;
import me.matl114.events.RenderListener;
import me.matl114.events.impl.Render3D;
import me.matl114.exampleplugin.SpawnToolsPlugin;
import me.matl114.hacks.api.BaseModule;
import me.matl114.hacks.api.ModulePath;
import me.matl114.hacks.utils.EntityUtils;
import me.matl114.hacks.utils.RenderUtils;
import me.matl114.hacks.utils.config.WrapRGBA;
import me.matl114.managers.Configs;
import me.matl114.managers.config.ConfigEnum;
import me.matl114.managers.config.EnumRef;
import me.matl114.managers.config.FlagRef;
import me.matl114.managers.config.IntRef;
import me.matl114.managers.config.KeyBindRef;
import me.matl114.managers.config.ListRef;
import me.matl114.managers.config.NBTRef;
import me.matl114.managers.input.MultiKeyBind;
import me.matl114.utils.InventoryUtils;
import me.matl114.utils.collections.IndexEntry;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.text.TextColor;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

public final class LavaCaster extends BaseModule {
    private static final int TARGET_X = 2;
    private static final int TARGET_Z = 2;

    private static final float CAST_YAW = -45f;
    private static final float CAST_PITCH = 40f;

    private final Set<Block> buildBlockSet = new HashSet<>();
    private final Set<BlockPos> lastLavaSet = new HashSet<>();
    private List<BlockPos> newLavaList = new ArrayList<>();
    private int tickCounter;
    private int stableCount;
    private int lavaWaitTick;
    private long totalTick;
    private int castLayer;
    private BlockPos lastPlayerPos = BlockPos.ORIGIN;
    private Phase phase = Phase.PLACE_LAVA;
    private boolean jumpKeyOverridden;

    private final ModulePath lavaCaster = makePath(SpawnToolsPlugin.LAVACASTER_CONFIG, "lavacaster");
    private final ModulePath renderPath = lavaCaster.add("render");
    private final ModulePath newLavaPath = renderPath.add("new-lava");

    public final FlagRef enable = flagBuilder(lavaCaster.addEnable()).build();

    public final KeyBindRef hotkey = moduleEntry(lavaCaster.addHotkey(), new MultiKeyBind(), lavaCaster.addEnable())
            .build();

    public final IntRef checkInterval = intBuilder(lavaCaster.add("check-interval"))
            .defaultValue(60)
            .validator(Configs.intRange(15, 12000))
            .build();

    public final IntRef checkRadius = intBuilder(lavaCaster.add("check-radius"))
            .defaultValue(72)
            .validator(Configs.intRange(16, 1024))
            .build();

    public final IntRef checkBottom = intBuilder(lavaCaster.add("check-bottom"))
            .defaultValue(50)
            .validator(Configs.intRange(-64, 320))
            .build();

    public final ListRef buildBlocks = builder(lavaCaster.add("build-blocks"), ListRef.TYPE)
            .defaultValue(List.of("dirt", "cobblestone"))
            .listValidator(id -> Identifier.tryParse(id) != null)
            .updateListener(this::refreshBuildBlocks)
            .build();

    public final FlagRef render = flagBuilder(renderPath.addEnable(), true).build();

    public final EnumRef<ShapeMode> shapeMode = builder(renderPath.add("shape-mode"), ShapeMode.class)
            .defaultValue(ShapeMode.BOTH)
            .show(render::get)
            .build();

    public final NBTRef<WrapRGBA> sideColor = builder(renderPath.add("side-color"), WrapRGBA.class)
            .defaultValue(new WrapRGBA(TextColor.fromRgb(0xFF0000), 10))
            .show(render::get)
            .build();

    public final NBTRef<WrapRGBA> lineColor = builder(renderPath.add("line-color"), WrapRGBA.class)
            .defaultValue(new WrapRGBA(TextColor.fromRgb(0xFF0000), 200))
            .show(render::get)
            .build();

    public final FlagRef renderNewLava = flagBuilder(newLavaPath.addEnable(), true).build();

    public final EnumRef<ShapeMode> newLavaShapeMode = builder(newLavaPath.add("shape-mode"), ShapeMode.class)
            .defaultValue(ShapeMode.LINES)
            .show(renderNewLava::get)
            .build();

    public final NBTRef<WrapRGBA> newLavaSideColor = builder(newLavaPath.add("side-color"), WrapRGBA.class)
            .defaultValue(new WrapRGBA(TextColor.fromRgb(0xFFFF00), 10))
            .show(renderNewLava::get)
            .build();

    public final NBTRef<WrapRGBA> newLavaLineColor = builder(newLavaPath.add("line-color"), WrapRGBA.class)
            .defaultValue(new WrapRGBA(TextColor.fromRgb(0xFFFF00), 200))
            .show(renderNewLava::get)
            .build();

    public LavaCaster() {
        super("LavaCaster");
        bindFlag(enable);
    }

    @Override
    public void registerAll() {
        super.registerAll();
        registerListener(Listener.getPreTick(), this::onTick);
        registerListener(RenderListener.getRender3DEvent(), this::onRender3D);
    }

    @Override
    public void onEnableModule() {
        super.onEnableModule();
        stableCount = 0;
        tickCounter = 0;
        lavaWaitTick = 0;
        if (checkNull()) {
            return;
        }
        if (!isSameColumn(mc.player.getBlockPos(), lastPlayerPos)) {
            phase = Phase.PLACE_LAVA;
            castLayer = 0;
            totalTick = 0;
            logI18N("message.module.lava-caster.reset-position");
        } else {
            logI18N("message.module.lava-caster.keep-position");
        }
    }

    @Override
    public void onDisableModule() {
        super.onDisableModule();
        releaseJumpKey();
        lastLavaSet.clear();
        newLavaList.clear();
        logI18N("message.module.lava-caster.summary", castLayer, totalTick / 20);
        if (checkNull()) {
            return;
        }
        lastPlayerPos = mc.player.getBlockPos();
    }

    private void onTick() {
        if (checkNull() || !enable.get()) {
            return;
        }
        tickCounter++;
        totalTick++;
        switch (phase) {
            case PLACE_LAVA -> {
                if (tickCounter == 1) {
                    resetRotation();
                }
                if (tickCounter == 5) {
                    useBucket(Items.LAVA_BUCKET, UseStatus.PLACE_LAVA);
                }
                if (tickCounter >= 8) {
                    lavaWaitTick = 0;
                    tickCounter = 0;
                    phase = Phase.WAIT_LAVA;
                }
            }
            case WAIT_LAVA -> {
                lavaWaitTick++;
                if (tickCounter >= checkInterval.get()) {
                    tickCounter = 0;
                    Set<BlockPos> currentLavaSet = scanLava(mc.player.getBlockPos());
                    if (currentLavaSet.equals(lastLavaSet)) {
                        stableCount++;
                        if (stableCount >= 2) {
                            stableCount = 0;
                            tickCounter = 0;
                            phase = Phase.COOLING_LAVA;
                        }
                    } else {
                        stableCount = 0;
                    }
                    newLavaList = currentLavaSet.stream()
                            .filter(pos -> !lastLavaSet.contains(pos))
                            .collect(Collectors.toCollection(ArrayList::new));
                    lastLavaSet.clear();
                    lastLavaSet.addAll(currentLavaSet);
                }
            }
            case COOLING_LAVA -> {
                if (tickCounter == 1) {
                    resetRotation();
                }
                if (tickCounter == 2) {
                    useBucket(Items.BUCKET, UseStatus.PICK_UP_LAVA);
                }
                if (tickCounter == 3) {
                    placeBlock(mc.player.getBlockPos().add(TARGET_X, -1, TARGET_Z));
                }
                if (tickCounter == 4) {
                    useBucket(Items.WATER_BUCKET, UseStatus.PLACE_WATER);
                }
                if (tickCounter >= 20) {
                    useBucket(Items.BUCKET, UseStatus.PICK_UP_WATER);
                    castLayer++;
                    logI18N("message.module.lava-caster.layer-finished", castLayer, lavaWaitTick / 20);
                    phase = Phase.UP_LAYER;
                    tickCounter = -1;
                }
            }
            case UP_LAYER -> {
                if (tickCounter == 0) {
                    setPitch(90f);
                }
                if (tickCounter == 1 || tickCounter == 15) {
                    setJumpPressed(true);
                }
                if (tickCounter == 2 || tickCounter == 16) {
                    setJumpPressed(false);
                }
                if (tickCounter == 6 || tickCounter == 20) {
                    placeBlock(mc.player.getBlockPos().down());
                }
                if (tickCounter == 22) {
                    setPitch(55f);
                }
                if (tickCounter == 26) {
                    placeBlock(mc.player.getBlockPos().add(TARGET_X, -2, TARGET_Z));
                }
                if (tickCounter >= 30) {
                    setPitch(45f);
                    phase = Phase.PLACE_LAVA;
                    tickCounter = 0;
                }
            }
        }
    }

    private void onRender3D(Event<Render3D> event) {
        if (checkNull() || !enable.get()) {
            return;
        }
        MatrixStack stack = event.context().stack();
        RenderUtils.startDrawVirtual(stack);
        try {
            if (render.get()) {
                drawBox(
                        stack,
                        mc.player.getBlockPos().add(TARGET_X, -1, TARGET_Z),
                        shapeMode.get(),
                        sideColor.get(),
                        lineColor.get()
                );
            }
            if (renderNewLava.get()) {
                ShapeMode mode = newLavaShapeMode.get();
                WrapRGBA side = newLavaSideColor.get();
                WrapRGBA line = newLavaLineColor.get();
                for (BlockPos pos : newLavaList) {
                    drawBox(stack, pos, mode, side, line);
                }
            }
        } finally {
            RenderUtils.stopDrawVirtual(stack);
        }
    }

    private static void drawBox(MatrixStack stack, BlockPos pos, ShapeMode mode, WrapRGBA side, WrapRGBA line) {
        Vec3d min = new Vec3d(pos.getX(), pos.getY(), pos.getZ());
        Vec3d max = min.add(1, 1, 1);
        if (mode != ShapeMode.LINES) {
            RenderUtils.drawSolidBox(stack, min, max, toAwtColor(side));
        }
        if (mode != ShapeMode.SIDES) {
            RenderUtils.drawOutlinedBox(stack, min, max, toAwtColor(line));
        }
    }

    private static Color toAwtColor(WrapRGBA color) {
        return new Color(color.color(), true);
    }

    private void resetRotation() {
        setRotation(CAST_YAW, CAST_PITCH);
    }

    private void setRotation(float yaw, float pitch) {
        if (checkNull()) {
            return;
        }
        EntityUtils.setEntityYawSafe(mc.player, yaw);
        EntityUtils.setEntityPitchSafe(mc.player, pitch);
    }

    private void setPitch(float pitch) {
        if (checkNull()) {
            return;
        }
        EntityUtils.setEntityPitchSafe(mc.player, pitch);
    }

    private void setJumpPressed(boolean pressed) {
        if (checkNull()) {
            return;
        }
        mc.options.jumpKey.setPressed(pressed);
        jumpKeyOverridden = pressed;
    }

    private void releaseJumpKey() {
        if (!jumpKeyOverridden) {
            return;
        }
        jumpKeyOverridden = false;
        mc.options.jumpKey.setPressed(false);
    }

    private void useBucket(Item bucket, UseStatus status) {
        IndexEntry<ItemStack> item = InventoryUtils.findPlayerHotBarItem(stack -> stack.isOf(bucket), false, false);
        if (item == null) {
            BlockState target = mc.world.getBlockState(mc.player.getBlockPos().add(TARGET_X, -1, TARGET_Z));
            if (!target.isOf(Blocks.LAVA) || status != UseStatus.PLACE_LAVA) {
                logI18N("message.module.lava-caster.no-bucket");
                enable.set(false);
            }
            return;
        }
        InventoryUtils.setSelectedSlot(item.index());
        mc.interactionManager.interactItem(mc.player, Hand.MAIN_HAND);
        mc.player.swingHand(Hand.MAIN_HAND);
    }

    private void placeBlock(BlockPos targetPos) {
        IndexEntry<ItemStack> item = InventoryUtils.findPlayerHotBarItem(this::isBuildBlock, false, false);
        if (item == null) {
            logI18N("message.module.lava-caster.no-block");
            enable.set(false);
            return;
        }
        InventoryUtils.setSelectedSlot(item.index());
        BlockHitResult hitResult =
                new BlockHitResult(Vec3d.ofBottomCenter(targetPos), Direction.UP, targetPos.down(), false);
        mc.interactionManager.interactBlock(mc.player, Hand.MAIN_HAND, hitResult);
        resetRotation();
    }

    private boolean isBuildBlock(ItemStack stack) {
        return !stack.isEmpty()
                && stack.getItem() instanceof BlockItem blockItem
                && buildBlockSet.contains(blockItem.getBlock());
    }

    private void refreshBuildBlocks(List<String> ids) {
        buildBlockSet.clear();
        for (String id : ids) {
            Identifier identifier = Identifier.tryParse(id);
            if (identifier == null) {
                continue;
            }
            Registries.BLOCK.getOptionalValue(identifier).ifPresent(buildBlockSet::add);
        }
    }

    private Set<BlockPos> scanLava(BlockPos playerPos) {
        Set<BlockPos> lavaPositions = new HashSet<>();
        int radiusXZ = checkRadius.get();
        // 配置的底部高于玩家时按玩家所在层扫描，避免出现 minY > maxY 的空扫描。
        int minY = Math.min(checkBottom.get(), playerPos.getY());
        int maxY = playerPos.getY();
        BlockPos.Mutable mutable = new BlockPos.Mutable();
        for (int dx = -radiusXZ; dx <= radiusXZ; dx++) {
            for (int dz = -radiusXZ; dz <= radiusXZ; dz++) {
                for (int y = minY; y <= maxY; y++) {
                    mutable.set(playerPos.getX() + dx, y, playerPos.getZ() + dz);
                    if (mc.world.getBlockState(mutable).isOf(Blocks.LAVA)) {
                        lavaPositions.add(mutable.toImmutable());
                    }
                }
            }
        }
        return lavaPositions;
    }

    private static boolean isSameColumn(BlockPos first, BlockPos second) {
        return first.getX() == second.getX() && first.getZ() == second.getZ();
    }

    private enum Phase {
        PLACE_LAVA,
        WAIT_LAVA,
        COOLING_LAVA,
        UP_LAYER
    }

    private enum UseStatus {
        PLACE_LAVA,
        PICK_UP_LAVA,
        PLACE_WATER,
        PICK_UP_WATER
    }

    public enum ShapeMode implements ConfigEnum {
        LINES,
        SIDES,
        BOTH;

        @Override
        public String getConfigEnumType() {
            return "lavacaster_shape_mode";
        }
    }
}
