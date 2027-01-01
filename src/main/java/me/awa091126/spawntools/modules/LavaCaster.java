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
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

public final class LavaCaster extends BaseModule {
    private final Set<Block> buildBlockSet = new HashSet<>();
    private final Set<BlockPos> lastLavaSet = new HashSet<>();
    private List<BlockPos> newLavaList = new ArrayList<>();
    private int tickCounter;
    private int stableCount;
    private int lavaWaitTick;
    private long totalTick;
    private int castLayer;
    private BlockPos lastPlayerPos = BlockPos.ZERO;
    private BlockPos lavaPos = BlockPos.ZERO;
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
        if (mc.player == null || mc.level == null) return;
        if (mc.hitResult instanceof BlockHitResult hit && hit.getDirection() == Direction.UP
                && mc.level.getBlockState(hit.getBlockPos()).isFaceSturdy(mc.level, hit.getBlockPos(), hit.getDirection())
        ) {
            if (mc.player.blockPosition().getY() - hit.getBlockPos().getY() > 3) {
                logI18N("message.module.lavacaster.too-high");
                enable.set(false);
                return;
            } else {
                lavaPos = hit.getBlockPos().above();
            }
        } else {
            logI18N("message.module.lavacaster.no-crosshair-target");
            enable.set(false);
            return;
        }

        if (!(mc.player.blockPosition().getX() == lastPlayerPos.getX() && mc.player.blockPosition().getZ() == lastPlayerPos.getZ())) {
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
            mc.options.keyJump.setDown(false);
        }
        lastLavaSet.clear();
        newLavaList.clear();
        logI18N("message.module.lavacaster.summary", castLayer, totalTick / 20);
        if (mc.player == null || mc.level == null) return;
        lastPlayerPos = mc.player.blockPosition();
    }

    private void onTick() {
        if (mc.player == null || mc.level == null || !enable.get()) return;
        tickCounter++;
        totalTick++;
        switch (phase) {
            case PLACE_LAVA -> {
                if (tickCounter == 1) {
                    setRotation(Vec3.atBottomCenterOf(lavaPos));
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
                    if (mc.level.getBlockState(lavaPos).getBlock() == Blocks.LAVA && currentLavaSet.equals(lastLavaSet)) {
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
                    setRotation(Vec3.atBottomCenterOf(lavaPos));
                }
                if (tickCounter == 2) {
                    useBucket(Items.BUCKET, UseStatus.PICK_UP_LAVA);
                }
                if (tickCounter == 4) {
                    placeBlock(lavaPos);
                }
                if (tickCounter == 5) {
                    setRotation(Vec3.atBottomCenterOf(lavaPos.above()));
                }
                if (tickCounter == 6) {
                    useBucket(Items.WATER_BUCKET, UseStatus.PLACE_WATER);
                }
                if (tickCounter >= 25) {
                    useBucket(Items.BUCKET, UseStatus.PICK_UP_WATER);
                    lavaPos = lavaPos.above().above();
                    castLayer++;
                    logI18N("message.module.lavacaster.layer-finished", castLayer, lavaWaitTick / 20);
                    phase = Phase.UP_LAYER;
                    tickCounter = 0;
                }
            }
            case UP_LAYER -> {
                if (tickCounter == 2) {
                    setRotation(Vec3.atBottomCenterOf(lavaPos.below()));
                }
                if (tickCounter == 4) {
                    placeBlock(lavaPos.below());
                }
                if (tickCounter == 6) {
                    setRotation(Vec3.atCenterOf(mc.player.blockPosition().below()));
                }
                if (tickCounter == 8 || tickCounter == 21) {
                    mc.options.keyJump.setDown(true);
                    jumpKeyOverridden = true;
                }
                if (tickCounter == 9 || tickCounter == 22) {
                    mc.options.keyJump.setDown(false);
                    jumpKeyOverridden = false;
                }
                if (tickCounter == 13 || tickCounter == 26) {
                    placeBlock(mc.player.blockPosition().below());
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
        if (mc.player == null || mc.level == null || !enable.get()) return;
        PoseStack stack = event.context().stack();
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
        if (!equip(stack -> stack.getItem() == bucket)) {
            BlockState target = mc.level.getBlockState(lavaPos);
            if (target.getBlock() != Blocks.LAVA || status != UseStatus.PLACE_LAVA) {
                logI18N("message.module.lavacaster.no-bucket", bucket.getName(new ItemStack(bucket)));
                enable.set(false);
            }
            return;
        }
        Vec3 aim = switch (status) {
            case PLACE_LAVA -> Vec3.atBottomCenterOf(lavaPos);
            case PICK_UP_LAVA -> Vec3.atCenterOf(lavaPos);
            case PLACE_WATER, PICK_UP_WATER -> Vec3.atBottomCenterOf(lavaPos.above());
        };
        Vec2 rot = EntityUtils.rotationToPitchYaw(aim.subtract(mc.player.getEyePosition()));
        if(!InteractionTasks.interactItem(InteractionHand.MAIN_HAND, rot.x, rot.y, true, true)) {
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
                        mc.player.position(), targetPos, false, false);
        if (hit == null) {
            logI18N("message.module.lavacaster.cannot-place-block");
            enable.set(false);
            return;
        }
        InteractionTasks.handlePlaceMode(LegalInteractMode.LEGACY_SLIENT_ROT, hit.val(), InteractionHand.MAIN_HAND, true);
    }

    private boolean equip(Predicate<ItemStack> predicate) {
        IndexEntry<ItemStack> found = InventoryUtils.findPlayerItem(predicate, false, false);
        return found != null && InvExtra.INSTANCE.swapItemToHotbarCache(found.index()) != null;
    }

    private void setRotation(Vec3 vec3d) {
        EntityUtils.setEntityYawSafe(mc.player, EntityUtils.rotationToYaw(vec3d.subtract(mc.player.getEyePosition())));
        EntityUtils.setEntityPitchSafe(mc.player, EntityUtils.rotationToPitch(vec3d.subtract(mc.player.getEyePosition())));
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
            if (!BuiltInRegistries.BLOCK.containsKey(identifier)) {
                continue;
            }
            BuiltInRegistries.BLOCK.getOptional(identifier).ifPresent(buildBlockSet::add);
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
                    if (mc.level.getBlockState(mutable).getBlock() == Blocks.LAVA) {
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

        int centerChunkX = SectionPos.blockToSectionCoord(lavaSourcePos.getX());
        int centerChunkZ = SectionPos.blockToSectionCoord(lavaSourcePos.getZ());
        int minSection = SectionPos.blockToSectionCoord(minY);
        int maxSection = SectionPos.blockToSectionCoord(maxY);

        // 历遍半径内区块
        for (int cx = centerChunkX - chunkRadius; cx <= centerChunkX + chunkRadius; cx++) {
            for (int cz = centerChunkZ - chunkRadius; cz <= centerChunkZ + chunkRadius; cz++) {
                if (!mc.level.isLoaded(new BlockPos(cx << 4, minY, cz << 4))) continue;
                LevelChunk chunk = mc.level.getChunk(cx, cz);
                LevelChunkSection[] sections = chunk.getSections();
                int bottomSection = chunk.getMinSectionY();

                // 历遍子区块
                for (int sy = minSection; sy <= maxSection; sy++) {
                    int index = sy - bottomSection;
                    if (index < 0 || index >= sections.length) continue;
                    LevelChunkSection section = sections[index];
                    if (section == null || section.hasOnlyAir()) continue;
                    if (!section.getStates().maybeHas(state -> state.getBlock() == Blocks.LAVA)) continue;

                    int baseX = cx << 4, baseY = sy << 4, baseZ = cz << 4;
                    for (int lx = 0; lx < 16; lx++) {
                        for (int lz = 0; lz < 16; lz++) {
                            for (int ly = 0; ly < 16; ly++) {
                                int y = baseY + ly;
                                if (y < minY || y > maxY) continue;
                                if (section.getBlockState(lx, ly, lz).getBlock() == Blocks.LAVA) {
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

}
