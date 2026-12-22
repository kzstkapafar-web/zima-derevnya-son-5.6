package ru.yule.deer;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import it.unimi.dsi.fastutil.ints.IntList;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.world.entity.npc.VillagerType;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.FireworkExplosion;
import net.minecraft.world.item.component.Fireworks;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Одна праздничная деревня на мир: поиск зимнего биома, постройка, жители, салют. */
@EventBusSubscriber(modid = YuleDeer.ID)
public final class Location {
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private static final int SKIRT = 14;
    private static final TagKey<Biome> SNOWY =
            TagKey.create(Registries.BIOME, ResourceLocation.fromNamespaceAndPath("c", "is_snowy"));
    private static int showTicks = 0;

    // ---------- сохранённое состояние ----------
    public static class Data extends SavedData {
        boolean built;
        BlockPos origin = BlockPos.ZERO, spawn = BlockPos.ZERO, button = BlockPos.ZERO;
        final List<BlockPos> launch = new ArrayList<>();

        static Data load(CompoundTag tag, HolderLookup.Provider provider) {
            Data d = new Data();
            d.built = tag.getBoolean("built");
            d.origin = BlockPos.of(tag.getLong("origin"));
            d.spawn = BlockPos.of(tag.getLong("spawn"));
            d.button = BlockPos.of(tag.getLong("button"));
            for (long l : tag.getLongArray("launch")) d.launch.add(BlockPos.of(l));
            return d;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider provider) {
            tag.putBoolean("built", built);
            tag.putLong("origin", origin.asLong());
            tag.putLong("spawn", spawn.asLong());
            tag.putLong("button", button.asLong());
            tag.putLongArray("launch", launch.stream().mapToLong(BlockPos::asLong).toArray());
            return tag;
        }

        static Data get(ServerLevel level) {
            return level.getDataStorage().computeIfAbsent(new SavedData.Factory<>(Data::new, Data::load, null), "yuledeer_location");
        }
    }

    // ---------- события ----------
    @SubscribeEvent
    public static void onStarted(ServerStartedEvent event) {
        MinecraftServer server = event.getServer();
        ServerLevel level = server.overworld();
        Data data = Data.get(level);
        showTicks = 0;
        if (data.built || level.getChunkSource().getGenerator() instanceof FlatLevelSource) return;

        var found = level.findClosestBiome3d(h -> h.is(net.minecraft.world.level.biome.Biomes.SNOWY_PLAINS)
                || h.is(net.minecraft.world.level.biome.Biomes.SNOWY_TAIGA), level.getSharedSpawnPos(), 6400, 32, 64);
        if (found == null) return;
        try {
            build(level, chooseSite(level, found.getFirst()), data);
        } catch (IOException | CommandSyntaxException e) {
            throw new IllegalStateException("Не удалось построить праздничную локацию", e);
        }
        level.setDefaultSpawnPos(data.spawn, 180.0F);
        level.getGameRules().getRule(GameRules.RULE_SPAWN_RADIUS).set(0, server);
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        ServerLevel level = player.server.overworld();
        Data data = Data.get(level);
        if (!data.built) {
            player.sendSystemMessage(Component.literal("Праздничная локация не построена: нужен обычный (не плоский) мир с зимним биомом."));
            return;
        }
        if (!player.getPersistentData().getBoolean("yuledeer_welcomed")) {
            player.teleportTo(level, data.spawn.getX() + 0.5, data.spawn.getY(), data.spawn.getZ() + 0.5, 180.0F, 0.0F);
            player.getInventory().add(new net.minecraft.world.item.ItemStack(YuleDeer.DEER_GIFT.get()));
            player.getPersistentData().putBoolean("yuledeer_welcomed", true);
        }
    }

    @SubscribeEvent
    public static void onButton(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getLevel() instanceof ServerLevel level) || event.getHand() != InteractionHand.MAIN_HAND) return;
        if (level != level.getServer().overworld()) return;
        Data data = Data.get(level);
        if (data.built && event.getPos().equals(data.button) && showTicks == 0) showTicks = 400; // 20 секунд
    }

    @SubscribeEvent
    public static void onTick(ServerTickEvent.Post event) {
        ServerLevel level = event.getServer().overworld();
        Data data = Data.get(level);
        if (!data.built) return;
        if (showTicks > 0) {
            showTicks--;
            if (showTicks % 6 == 0) launch(level, data);
            if (showTicks < 40 && showTicks % 4 == 0) launch(level, data); // финальный залп
        }
        // крестьяне, ушедшие слишком далеко, возвращаются домой
        if (event.getServer().getTickCount() % 200 == 0 && level.isLoaded(data.origin)) {
            for (Villager v : level.getEntitiesOfClass(Villager.class, new AABB(data.origin).inflate(200),
                    v -> v.getPersistentData().contains("yule_home"))) {
                BlockPos home = BlockPos.of(v.getPersistentData().getLong("yule_home"));
                double dx = v.getX() - home.getX(), dz = v.getZ() - home.getZ();
                // застрял: хочет идти, но уже 20 секунд не сдвигается с места, или оказался внутри блока
                CompoundTag memo = v.getPersistentData();
                boolean still = v.blockPosition().asLong() == memo.getLong("yule_last")
                        && !v.getNavigation().isDone() && !v.isSleeping() && !v.isTrading();
                int stuck = still ? memo.getInt("yule_stuck") + 1 : 0;
                memo.putLong("yule_last", v.blockPosition().asLong());
                boolean lost = dx * dx + dz * dz > 24 * 24 || stuck >= 2 || v.isInWall();
                if (lost && !v.isTrading()) {
                    v.stopSleeping();
                    v.getNavigation().stop();
                    v.teleportTo(home.getX() + 0.5, home.getY(), home.getZ() + 0.5);
                    stuck = 0;
                }
                memo.putInt("yule_stuck", stuck);
            }
        }
    }

    private static void launch(ServerLevel level, Data data) {
        var random = level.random;
        BlockPos pad = data.launch.get(random.nextInt(data.launch.size()));
        int[] colors = {0xFF2A2A, 0x2AFF55, 0xFFD52A, 0x3A8CFF, 0xFF55DD, 0xFFFFFF};
        var shapes = FireworkExplosion.Shape.values();
        var shape = shapes[random.nextInt(shapes.length)];
        if (shape == FireworkExplosion.Shape.CREEPER) shape = FireworkExplosion.Shape.STAR;
        var explosion = new FireworkExplosion(shape,
                IntList.of(colors[random.nextInt(6)], colors[random.nextInt(6)]),
                IntList.of(colors[random.nextInt(6)]), random.nextBoolean(), random.nextBoolean());
        ItemStack rocket = new ItemStack(Items.FIREWORK_ROCKET);
        rocket.set(DataComponents.FIREWORKS, new Fireworks(1 + random.nextInt(2), List.of(explosion)));
        level.addFreshEntity(new FireworkRocketEntity(level, pad.getX() + 0.5, pad.getY() + 0.2, pad.getZ() + 0.5, rocket));
    }

    // ---------- выбор места: ровнее и без воды ----------
    private static BlockPos chooseSite(ServerLevel level, BlockPos start) {
        var generator = level.getChunkSource().getGenerator();
        var state = level.getChunkSource().randomState();
        BlockPos best = null;
        int bestScore = Integer.MAX_VALUE;
        for (int ox = -240; ox <= 240; ox += 48) {
            for (int oz = -240; oz <= 240; oz += 48) {
                List<Integer> heights = new ArrayList<>();
                int bad = 0;
                for (int dx = -128; dx <= 128; dx += 32) {
                    for (int dz = -128; dz <= 128; dz += 32) {
                        int x = start.getX() + ox + dx, z = start.getZ() + oz + dz;
                        int surface = generator.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, level, state);
                        int floor = generator.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, level, state);
                        if (surface != floor) bad += 6;
                        if (!level.getBiome(new BlockPos(x, surface, z)).is(SNOWY)) bad += 10;
                        heights.add(floor);
                    }
                }
                Collections.sort(heights);
                int score = heights.get(heights.size() - 1) - heights.get(0) + bad;
                if (score < bestScore) {
                    bestScore = score;
                    int y = Math.max(heights.get(heights.size() / 2), level.getSeaLevel() + 2);
                    best = new BlockPos(start.getX() + ox, y - 1, start.getZ() + oz); // y = верхний блок земли
                }
            }
        }
        return best;
    }

    // ---------- строительство ----------
    private static boolean isGround(BlockState s) {
        return s.blocksMotion() && !s.is(BlockTags.LEAVES) && !s.is(BlockTags.LOGS);
    }

    private static int groundY(ServerLevel level, int x, int z) {
        level.getChunk(x >> 4, z >> 4);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z), z);
        while (p.getY() > level.getMinBuildHeight() && !isGround(level.getBlockState(p))) p.move(0, -1, 0);
        return p.getY();
    }

    /** Убирает всё выше y и заполняет пустоты под y, чтобы ничего не висело. */
    private static void prepareColumn(ServerLevel level, int x, int z, int y, int fillFrom) {
        level.getChunk(x >> 4, z >> 4);
        int top = Math.max(level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z), y + 60);
        for (int cy = top; cy > y; cy--) {
            BlockPos p = new BlockPos(x, cy, z);
            if (!level.getBlockState(p).isAir()) level.setBlock(p, Blocks.AIR.defaultBlockState(), FLAGS);
        }
        for (int cy = fillFrom; cy > level.getMinBuildHeight(); cy--) {
            BlockPos p = new BlockPos(x, cy, z);
            BlockState s = level.getBlockState(p);
            if (isGround(s) && s.getFluidState().isEmpty()) break;
            level.setBlock(p, Blocks.STONE.defaultBlockState(), FLAGS);
        }
    }

    private static long key(int x, int z) {
        return ((long) x << 32) ^ (z & 0xffffffffL);
    }

    private static void build(ServerLevel level, BlockPos o, Data data) throws IOException, CommandSyntaxException {
        var lookup = level.holderLookup(Registries.BLOCK);
        List<BlockState> palette = new ArrayList<>();
        Map<Long, int[]> columns = new LinkedHashMap<>();
        List<int[]> blocks = new ArrayList<>();
        List<String[]> markers = new ArrayList<>();

        InputStream in = Location.class.getResourceAsStream("/yuledeer_blueprint.txt");
        if (in == null) throw new IOException("нет yuledeer_blueprint.txt");
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            for (String line; (line = reader.readLine()) != null; ) {
                String[] a = line.split(" ");
                switch (a[0]) {
                    case "P" -> palette.add(BlockStateParser.parseForBlock(lookup, a[1], false).blockState());
                    case "C" -> columns.put(key(Integer.parseInt(a[1]), Integer.parseInt(a[2])),
                            new int[]{Integer.parseInt(a[1]), Integer.parseInt(a[2]), Integer.parseInt(a[3])});
                    case "B" -> blocks.add(new int[]{Integer.parseInt(a[1]), Integer.parseInt(a[2]), Integer.parseInt(a[3]), Integer.parseInt(a[4])});
                    case "M" -> markers.add(a);
                    default -> { }
                }
            }
        }

        // кольцо плавного перехода к природному рельефу: {x, z, расстояние, высота края}
        Map<Long, int[]> ring = new LinkedHashMap<>();
        for (int d = 1; d <= SKIRT + 14; d++) {
            Map<Long, int[]> previous = d == 1 ? columns : ring;
            List<int[]> front = new ArrayList<>();
            for (int[] c : previous.values()) {
                if (d > 1 && c[2] != d - 1) continue;
                int edge = d == 1 ? c[2] : c[3];
                for (int[] n : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                    int x = c[0] + n[0], z = c[1] + n[1];
                    if (!columns.containsKey(key(x, z)) && !ring.containsKey(key(x, z))) front.add(new int[]{x, z, d, edge});
                }
            }
            for (int[] f : front) ring.putIfAbsent(key(f[0], f[1]), f);
        }

        // дальняя кромка: только убрать деревья, чтобы не осталось обрубков крон
        for (int[] r : ring.values()) {
            if (r[2] <= SKIRT || r[2] > SKIRT + 6) continue;
            int x = o.getX() + r[0], z = o.getZ() + r[1];
            int ground = groundY(level, x, z);
            for (int y = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z); y > ground; y--) {
                level.setBlock(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState(), FLAGS);
            }
        }
        for (int[] r : ring.values()) {
            if (r[2] > SKIRT) continue;
            int x = o.getX() + r[0], z = o.getZ() + r[1];
            float t = r[2] / (float) (SKIRT + 1);
            int y = Math.round((o.getY() + r[3]) * (1 - t) + groundY(level, x, z) * t);
            prepareColumn(level, x, z, y, y - 1);
            boolean road = Math.abs(r[0]) <= 1 && r[1] > 0;
            level.setBlock(new BlockPos(x, y, z), road ? Blocks.DIRT_PATH.defaultBlockState() : Blocks.GRASS_BLOCK.defaultBlockState()
                    .setValue(net.minecraft.world.level.block.SnowyDirtBlock.SNOWY, true), FLAGS);
            if (!road) level.setBlock(new BlockPos(x, y + 1, z), Blocks.SNOW.defaultBlockState(), FLAGS);
        }
        for (int[] c : columns.values()) {
            prepareColumn(level, o.getX() + c[0], o.getZ() + c[1], o.getY() + c[2] - 4, o.getY() + c[2] - 4);
        }
        removeFloatingTrees(level, o, columns, ring);
        // блоки отсортированы снизу вверх, поэтому опора всегда ставится раньше
        for (int[] b : blocks) level.setBlock(o.offset(b[0], b[1], b[2]), palette.get(b[3]), FLAGS);

        data.origin = o;
        data.launch.clear();
        for (String[] m : markers) {
            BlockPos p = o.offset(Integer.parseInt(m[2]), Integer.parseInt(m[3]), Integer.parseInt(m[4]));
            switch (m[1]) {
                case "spawn" -> data.spawn = new BlockPos(p.getX(), groundY(level, p.getX(), p.getZ()) + 1, p.getZ());
                case "button" -> data.button = p;
                case "launch" -> data.launch.add(p);
                case "villager" -> villager(level, p, m[5]);
                case "reindeer" -> {
                    YuleReindeer deer = YuleDeer.REINDEER.get().create(level);
                    deer.moveTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, level.random.nextFloat() * 360, 0);
                    deer.setPersistenceRequired();
                    level.addFreshEntity(deer);
                }
                default -> { }
            }
        }
        data.built = true;
        data.setDirty();
    }

    // ---------- висящие обрубки деревьев вокруг деревни ----------
    private static boolean isTree(BlockState s) {
        return s.is(BlockTags.LOGS) || s.is(BlockTags.LEAVES);
    }

    /** Кроны, у которых срезали ствол, не держатся на земле: удаляем их вместе со снегом сверху. */
    private static void removeFloatingTrees(ServerLevel level, BlockPos o, Map<Long, int[]> columns, Map<Long, int[]> ring) {
        Set<BlockPos> seen = new HashSet<>();
        for (int[] r : ring.values()) {
            if (r[2] <= SKIRT + 6) continue; // внешняя полоса сразу за расчищенной зоной
            int x = o.getX() + r[0], z = o.getZ() + r[1];
            int ground = groundY(level, x, z);
            for (int y = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z); y > ground; y--) {
                BlockPos start = new BlockPos(x, y, z);
                if (!isTree(level.getBlockState(start)) || !seen.add(start)) continue;
                List<BlockPos> cluster = new ArrayList<>();
                Deque<BlockPos> queue = new ArrayDeque<>();
                queue.add(start);
                boolean supported = false;
                while (!queue.isEmpty()) {
                    BlockPos p = queue.poll();
                    cluster.add(p);
                    if (cluster.size() > 4000) { supported = true; break; } // сплошной лес не трогаем
                    if (level.getBlockState(p).is(BlockTags.LOGS) && isGround(level.getBlockState(p.below()))) supported = true;
                    for (BlockPos n : BlockPos.betweenClosed(p.offset(-1, -1, -1), p.offset(1, 1, 1))) {
                        if (columns.containsKey(key(n.getX() - o.getX(), n.getZ() - o.getZ()))) continue;
                        if (isTree(level.getBlockState(n)) && !seen.contains(n)) {
                            BlockPos fixed = n.immutable();
                            seen.add(fixed);
                            queue.add(fixed);
                        }
                    }
                }
                if (supported) continue;
                for (BlockPos p : cluster) {
                    if (level.getBlockState(p.above()).is(Blocks.SNOW)) level.setBlock(p.above(), Blocks.AIR.defaultBlockState(), FLAGS);
                    level.setBlock(p, Blocks.AIR.defaultBlockState(), FLAGS);
                }
            }
        }
    }

    private static void villager(ServerLevel level, BlockPos p, String profession) {
        Villager v = EntityType.VILLAGER.create(level);
        v.moveTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, level.random.nextFloat() * 360, 0);
        v.setVillagerData(new VillagerData(VillagerType.SNOW,
                BuiltInRegistries.VILLAGER_PROFESSION.get(ResourceLocation.withDefaultNamespace(profession)), 2));
        v.setPersistenceRequired();
        v.setInvulnerable(true);
        v.getPersistentData().putLong("yule_home", p.asLong());
        level.addFreshEntity(v);
    }
}
