package me.awa091126.spawntools.modules;

import java.awt.Color;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import me.matl114.events.Event;
import me.matl114.events.Listener;
import me.matl114.events.RenderListener;
import me.matl114.events.impl.Render3D;
import me.awa091126.spawntools.SpawnToolsPlugin;
import me.matl114.hacks.InteractionTasks;
import me.matl114.hacks.api.BaseModule;
import me.matl114.hacks.api.ModulePath;
import me.matl114.hacks.modules.inv.InvExtra;
import me.matl114.hacks.utils.EntityUtils;
import me.matl114.hacks.utils.RenderUtils;
import me.matl114.hacks.utils.config.WrapRGBA;
import me.matl114.hacks.utils.enums.LegalInteractMode;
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
import me.matl114.utils.collections.FlagEntry;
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
import net.minecraft.util.math.*;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.WorldChunk;

public final class LavaCaster extends BaseModule {
    private final Set<Block> buildBlockSet = new HashSet<>();
    private final Set<BlockPos> lastLavaSet = new HashSet<>();
    private List<BlockPos> newLavaList = new ArrayList<>();
    private int tickCounter;
    private int stableCount;
    private int lavaWaitTick;
    private long totalTick;
    private int castLayer;
    private BlockPos lastPlayerPos = BlockPos.ORIGIN;
    private BlockPos lavaPos = BlockPos.ORIGIN;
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
    public final IntRef checkChunkRadius = intBuilder(lavaCaster.add("check-chunk-radius"))
            .defaultValue(5)
            .validator(Configs.intRange(1, 32))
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
    public final FlagRef renderLavaSource = flagBuilder(renderPath.addEnable(), true)
            .build();
    public final EnumRef<ShapeMode> shapeMode = builder(renderPath.add("shape-mode"), ShapeMode.class)
            .defaultValue(ShapeMode.BOTH)
            .show(renderLavaSource::get)
            .build();
    public final NBTRef<WrapRGBA> sideColor = builder(renderPath.add("side-color"), WrapRGBA.class)
            .defaultValue(new WrapRGBA(TextColor.fromRgb(0xFF0000), 10))
            .show(renderLavaSource::get)
            .build();
    public final NBTRef<WrapRGBA> lineColor = builder(renderPath.add("line-color"), WrapRGBA.class)
            .defaultValue(new WrapRGBA(TextColor.fromRgb(0xFF0000), 200))
            .show(renderLavaSource::get)
            .build();
    public final FlagRef renderNewLava = flagBuilder(newLavaPath.addEnable(), true)
            .build();
    public final EnumRef<ShapeMode> newLavaShapeMode = builder(newLavaPath.add("shape-mode"), ShapeMode.class)
            .defaultValue(ShapeMode.LINE)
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
        if (mc.player == null || mc.world == null) return;
        if (mc.crosshairTarget instanceof BlockHitResult hit && hit.getSide() == Direction.UP
                && mc.world.getBlockState(hit.getBlockPos()).isSideSolidFullSquare(mc.world, hit.getBlockPos(), hit.getSide())
        ) {
            if (mc.player.getBlockPos().getY() - hit.getBlockPos().getY() > 3) {
                logI18N("message.module.lavacaster.too-high");
                enable.set(false);
                return;
            } else {
                lavaPos = hit.getBlockPos().up();
            }
        } else {
            logI18N("message.module.lavacaster.no-crosshair-target");
            enable.set(false);
            return;
        }

        if (!(mc.player.getBlockPos().getX() == lastPlayerPos.getX() && mc.player.getBlockPos().getZ() == lastPlayerPos.getZ())) {
            phase = Phase.PLACE_LAVA;
            castLayer = 0;
            totalTick = 0;
            logI18N("message.module.lavacaster.reset-position");
        } else {
            logI18N("message.module.lavacaster.keep-position");
        }
    }

    @Override
    public void onDisableModule() {
        super.onDisableModule();
        if (jumpKeyOverridden) {
            jumpKeyOverridden = false;
            mc.options.jumpKey.setPressed(false);
        }
        lastLavaSet.clear();
        newLavaList.clear();
        logI18N("message.module.lavacaster.summary", castLayer, totalTick / 20);
        if (mc.player == null || mc.world == null) return;
        lastPlayerPos = mc.player.getBlockPos();
    }

    private void onTick() {
        if (mc.player == null || mc.world == null || !enable.get()) return;
        tickCounter++;
        totalTick++;
        switch (phase) {
            case PLACE_LAVA -> {
                if (tickCounter == 1) {
                    setRotation(Vec3d.ofBottomCenter(lavaPos));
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
                    Set<BlockPos> currentLavaSet = scanLava(lavaPos);
                    if (mc.world.getBlockState(lavaPos).isOf(Blocks.LAVA) && currentLavaSet.equals(lastLavaSet)) {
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
                    setRotation(Vec3d.ofBottomCenter(lavaPos));
                }
                if (tickCounter == 2) {
                    useBucket(Items.BUCKET, UseStatus.PICK_UP_LAVA);
                }
                if (tickCounter == 4) {
                    placeBlock(lavaPos);
                }
                if (tickCounter == 5) {
                    setRotation(Vec3d.ofBottomCenter(lavaPos.up()));
                }
                if (tickCounter == 6) {
                    useBucket(Items.WATER_BUCKET, UseStatus.PLACE_WATER);
                }
                if (tickCounter >= 25) {
                    useBucket(Items.BUCKET, UseStatus.PICK_UP_WATER);
                    lavaPos = lavaPos.up().up();
                    castLayer++;
                    logI18N("message.module.lavacaster.layer-finished", castLayer, lavaWaitTick / 20);
                    phase = Phase.UP_LAYER;
                    tickCounter = 0;
                }
            }
            case UP_LAYER -> {
                if (tickCounter == 2) {
                    setRotation(Vec3d.ofBottomCenter(lavaPos.down()));
                }
                if (tickCounter == 4) {
                    placeBlock(lavaPos.down());
                }
                if (tickCounter == 6) {
                    setRotation(Vec3d.ofCenter(mc.player.getBlockPos().down()));
                }
                if (tickCounter == 8 || tickCounter == 21) {
                    mc.options.jumpKey.setPressed(true);
                    jumpKeyOverridden = true;
                }
                if (tickCounter == 9 || tickCounter == 22) {
                    mc.options.jumpKey.setPressed(false);
                    jumpKeyOverridden = false;
                }
                if (tickCounter == 13 || tickCounter == 26) {
                    placeBlock(mc.player.getBlockPos().down());
                }
                if (tickCounter >= 30) {
                    EntityUtils.setEntityPitchSafe(mc.player, (float) 45.0);
                    phase = Phase.PLACE_LAVA;
                    tickCounter = 0;
                }
            }
        }
    }

    private void onRender3D(Event<Render3D> event) {
        if (mc.player == null || mc.world == null || !enable.get()) return;
        MatrixStack stack = event.context().stack();
        RenderUtils.startDrawVirtual(stack);
        try {
            if (renderLavaSource.get()) {
                drawBox(
                        stack,
                        lavaPos,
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

    private void useBucket(Item bucket, UseStatus status) {
        if (!equip(stack -> stack.isOf(bucket))) {
            BlockState target = mc.world.getBlockState(lavaPos);
            if (!target.isOf(Blocks.LAVA) || status != UseStatus.PLACE_LAVA) {
                logI18N("message.module.lavacaster.no-bucket", bucket.getName());
                enable.set(false);
            }
            return;
        }
        Vec3d aim = switch (status) {
            case PLACE_LAVA -> Vec3d.ofBottomCenter(lavaPos);
            case PICK_UP_LAVA -> Vec3d.ofCenter(lavaPos);
            case PLACE_WATER, PICK_UP_WATER -> Vec3d.ofBottomCenter(lavaPos.up());
        };
        Vec2f rot = EntityUtils.rotationToPitchYaw(aim.subtract(mc.player.getEyePos()));
        if(!InteractionTasks.interactItem(Hand.MAIN_HAND, rot.x, rot.y, true, true)) {
            logI18N("message.module.lavacaster.cannot-place-liquid");
            enable.set(false);
        }
    }

    private void placeBlock(BlockPos targetPos) {
        if (!equip(this::isBuildBlock)) {
            logI18N("message.module.lavacaster.no-block");
            enable.set(false);
            return;
        }
        FlagEntry<BlockHitResult> hit =
                InteractionTasks.getPlaceSupportingResult(
                        mc.player.getEntityPos(), targetPos, false, false);
        if (hit == null) {
            logI18N("message.module.lavacaster.cannot-place-block");
            enable.set(false);
            return;
        }
        InteractionTasks.handlePlaceMode(LegalInteractMode.LEGACY_SLIENT_ROT, hit.val(), Hand.MAIN_HAND, true);
        setRotation(Vec3d.ofCenter(lavaPos));
    }

    private boolean equip(Predicate<ItemStack> predicate) {
        IndexEntry<ItemStack> found = InventoryUtils.findPlayerItem(predicate, false, false);
        return found != null && InvExtra.INSTANCE.swapItemToHotbarCache(found.index()) != null;
    }

    private void setRotation(Vec3d vec3d) {
        EntityUtils.setEntityYawSafe(mc.player, EntityUtils.rotationToYaw(vec3d.subtract(mc.player.getEyePos())));
        EntityUtils.setEntityPitchSafe(mc.player, EntityUtils.rotationToPitch(vec3d.subtract(mc.player.getEyePos())));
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
            if (!Registries.BLOCK.containsId(identifier)) {
                continue;
            }
            buildBlockSet.add(Registries.BLOCK.get(identifier));
        }
    }

    /*private Set<BlockPos> scanLava(BlockPos playerPos) {
        Set<BlockPos> lavaPositions = new HashSet<>();
        int radiusXZ = checkRadius.get();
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
    }*/

    private Set<BlockPos> scanLava(BlockPos lavaSourcePos) {
        Set<BlockPos> lavaPositions = new HashSet<>();
        int chunkRadius = checkChunkRadius.get();
        int minY = Math.min(checkBottom.get(), lavaSourcePos.getY());
        int maxY = lavaSourcePos.getY();

        int centerChunkX = ChunkSectionPos.getSectionCoord(lavaSourcePos.getX());
        int centerChunkZ = ChunkSectionPos.getSectionCoord(lavaSourcePos.getZ());
        int minSection = ChunkSectionPos.getSectionCoord(minY);
        int maxSection = ChunkSectionPos.getSectionCoord(maxY);

        // 历遍半径内区块
        for (int cx = centerChunkX - chunkRadius; cx <= centerChunkX + chunkRadius; cx++) {
            for (int cz = centerChunkZ - chunkRadius; cz <= centerChunkZ + chunkRadius; cz++) {
                if (!mc.world.isChunkLoaded(cx, cz)) continue;
                WorldChunk chunk = mc.world.getChunk(cx, cz);
                ChunkSection[] sections = chunk.getSectionArray();
                int bottomSection = chunk.getBottomSectionCoord();

                // 历遍子区块
                for (int sy = minSection; sy <= maxSection; sy++) {
                    int index = sy - bottomSection;
                    if (index < 0 || index >= sections.length) continue;
                    ChunkSection section = sections[index];
                    if (section == null || section.isEmpty()) continue;
                    if (!section.getBlockStateContainer().hasAny(state -> state.isOf(Blocks.LAVA))) continue;

                    int baseX = cx << 4, baseY = sy << 4, baseZ = cz << 4;
                    for (int lx = 0; lx < 16; lx++) {
                        for (int lz = 0; lz < 16; lz++) {
                            for (int ly = 0; ly < 16; ly++) {
                                int y = baseY + ly;
                                if (y < minY || y > maxY) continue;
                                if (section.getBlockState(lx, ly, lz).isOf(Blocks.LAVA)) {
                                    lavaPositions.add(new BlockPos(baseX + lx, y, baseZ + lz));
                                }
                            }
                        }
                    }

                }

            }
        }
        return lavaPositions;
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
        LINE,
        SIDE,
        BOTH;

        @Override
        public String getConfigEnumType() {
            return "lavacaster_shape_mode";
        }
    }
}
