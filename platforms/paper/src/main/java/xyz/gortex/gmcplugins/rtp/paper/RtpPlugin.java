// Copyright (c) 2026 gortex — https://gortex.xyz — https://gortex.xyz/gmcplugins
// SPDX-License-Identifier: GPL-3.0-only
// gortex | https://g-world.fun

package xyz.gortex.gmcplugins.rtp.paper;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Biome;
import org.bukkit.block.data.Waterlogged;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerTeleportEvent.TeleportCause;
import org.bukkit.event.world.WorldUnloadEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import xyz.gortex.gmcplugins.core.GCoreApi;
import xyz.gortex.gmcplugins.rtp.common.SearchRing;
import xyz.gortex.gmcplugins.rtp.internal.ChunkPreparation;

public final class RtpPlugin extends JavaPlugin implements Listener {
    private static final String USE_PERMISSION = "grtp.use";
    private static final int NETHER_LEVELS_PER_PROBE = 8;
    private final Map<UUID, Search> searches = new LinkedHashMap<>();
    private final Map<UUID, Long> cooldowns = new HashMap<>();
    private BukkitTask worker;
    private ChunkPreparation chunks;
    private SearchRing ring;
    private int probes;
    private int timeoutSeconds;
    private int countdownSeconds;
    private int cooldownSeconds;
    private int queueLimit;
    private Set<Material> allowedFloor;
    private Set<Material> hazards;
    private Set<Biome> excludedBiomes;
    private Set<String> worlds;
    private Set<World.Environment> environments;
    private int minY;
    private int maxY;

    @Override
    public void onEnable() {
        if (getServer().getServicesManager().load(GCoreApi.class) == null) {
            getLogger().severe("Сервис G-Core недоступен.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        saveDefaultConfig();
        try {
            ring = new SearchRing(number("min-radius", 0, 100_000), number("max-radius", 1, 100_000));
            probes = number("probes-per-tick", 1, 16);
            if (!getConfig().isBoolean("load-existing-chunks")) {
                throw new IllegalArgumentException("load-existing-chunks: ожидается true или false.");
            }
            chunks = new ChunkPreparation(getConfig().getBoolean("load-existing-chunks") ? probes : 0);
            timeoutSeconds = number("timeout-seconds", 1, 30);
            countdownSeconds = number("countdown-seconds", 0, 30);
            cooldownSeconds = number("cooldown-seconds", 0, 3600);
            queueLimit = number("queue-limit", 1, 128);
            minY = number("safety.min-y", 1, 254);
            maxY = number("safety.max-y", minY, 254);
            allowedFloor = choices("safety.allowed-floor", Material.class);
            hazards = choices("safety.hazards", Material.class);
            excludedBiomes = choices("safety.excluded-biomes", Biome.class);
            environments = choices("world-environments", World.Environment.class);
            worlds = new HashSet<>(getConfig().getStringList("worlds"));
            if (!getConfig().isList("worlds") || environments.isEmpty()
                    || environments.contains(World.Environment.CUSTOM)) {
                throw new IllegalArgumentException("Для RTP укажите список миров и поддерживаемых измерений.");
            }
            if (allowedFloor.isEmpty() || allowedFloor.stream().anyMatch(material -> !material.isBlock()
                    || !material.isSolid() || hazards.contains(material))) {
                throw new IllegalArgumentException("safety.allowed-floor: нужны твёрдые блоки вне списка опасностей.");
            }
        } catch (IllegalArgumentException invalid) {
            getLogger().severe(invalid.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        getServer().getPluginManager().registerEvents(this, this);
        worker = getServer().getScheduler().runTaskTimer(this, this::tick, 1, 1);
    }

    private int number(String key, int min, int max) {
        int value = getConfig().getInt(key);
        if (!getConfig().isInt(key) || value < min || value > max) {
            throw new IllegalArgumentException("Некорректная настройка " + key + " (" + min + "–" + max + ").");
        }
        return value;
    }

    private <E extends Enum<E>> Set<E> choices(String key, Class<E> type) {
        if (!getConfig().isList(key)) {
            throw new IllegalArgumentException("Ожидается список в " + key + ".");
        }
        Set<E> values = EnumSet.noneOf(type);
        for (Object entry : getConfig().getList(key)) {
            try {
                if (!(entry instanceof String)) {
                    throw new IllegalArgumentException();
                }
                values.add(Enum.valueOf(type, ((String) entry).toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException invalid) {
                throw new IllegalArgumentException("Некорректное значение в " + key + ": " + entry);
            }
        }
        return values;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(message("player-only"));
            return true;
        }
        Player player = (Player) sender;
        UUID id = player.getUniqueId();
        if (args.length == 1 && args[0].equalsIgnoreCase("cancel")) {
            player.sendMessage(message(searches.remove(id) == null ? "no-request" : "cancelled"));
            return true;
        }
        if (args.length != 0) {
            return false;
        }
        if (searches.containsKey(id)) {
            player.sendMessage(message("already-searching"));
        } else if (player.isDead() || !worlds.contains(player.getWorld().getName())
                || !environments.contains(player.getWorld().getEnvironment())) {
            player.sendMessage(message("world-disabled"));
        } else if (cooldowns.containsKey(id) && cooldowns.get(id) - System.nanoTime() > 0) {
            player.sendMessage(message("cooldown"));
        } else if (searches.size() >= queueLimit) {
            player.sendMessage(message("busy"));
        } else {
            long start = System.nanoTime() + TimeUnit.SECONDS.toNanos(countdownSeconds);
            searches.put(id, new Search(id, player.getLocation(), start,
                    start + TimeUnit.SECONDS.toNanos(timeoutSeconds)));
            player.sendMessage(countdownSeconds == 0 ? message("searching")
                    : message("countdown").replace("{seconds}", Integer.toString(countdownSeconds)));
        }
        return true;
    }

    private void tick() {
        long now = System.nanoTime();
        chunks.prune();
        cooldowns.values().removeIf(deadline -> deadline - now <= 0);
        int remainingProbes = probes;
        Iterator<Map.Entry<UUID, Search>> queued = searches.entrySet().iterator();
        Map<UUID, Search> retry = new LinkedHashMap<>();
        Map<Search, Location> ready = new LinkedHashMap<>();
        while (queued.hasNext()) {
            Map.Entry<UUID, Search> entry = queued.next();
            UUID id = entry.getKey();
            Search search = entry.getValue();
            Player player = getServer().getPlayer(id);
            if (player == null || player.isDead() || !player.hasPermission(USE_PERMISSION)
                    || !sameBlock(search.origin, player.getLocation())) {
                queued.remove();
                if (player != null) {
                    player.sendMessage(message("cancelled"));
                }
            } else if (search.deadline - now <= 0) {
                queued.remove();
                player.sendMessage(message("no-location"));
            } else if (remainingProbes > 0 && now - search.start >= 0
                    && (search.column == null || !search.column.waiting())) {
                remainingProbes--;
                Location destination = candidate(search);
                queued.remove();
                if (destination == null) {
                    retry.put(id, search);
                } else {
                    ready.put(search, destination);
                }
            }
        }
        searches.putAll(retry);
        for (Map.Entry<Search, Location> entry : ready.entrySet()) {
            Search search = entry.getKey();
            Player player = getServer().getPlayer(search.playerId);
            if (player == null) {
                continue;
            }
            if (player.isDead() || !player.hasPermission(USE_PERMISSION)
                    || !sameBlock(search.origin, player.getLocation()) || !safe(entry.getValue())) {
                player.sendMessage(message("cancelled"));
                continue;
            }
            Location destination = entry.getValue();
            if (player.teleport(destination.clone(), TeleportCause.COMMAND)
                    && sameBlock(destination, player.getLocation())
                    && safe(player.getLocation())) {
                if (cooldownSeconds > 0) {
                    cooldowns.put(search.playerId, System.nanoTime() + TimeUnit.SECONDS.toNanos(cooldownSeconds));
                }
                player.sendMessage(message("success"));
            } else {
                player.sendMessage(message("denied"));
            }
        }
    }

    private Location candidate(Search search) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        World world = search.origin.getWorld();
        if (search.column == null) {
            int dx = ring.coordinate(random);
            int dz = ring.coordinate(random);
            if (!ring.contains(dx, dz)) {
                return null;
            }
            Location spawn = world.getSpawnLocation();
            int x = spawn.getBlockX() + dx;
            int z = spawn.getBlockZ() + dz;
            if (!world.getWorldBorder().isInside(new Location(world, x + 0.5, minY, z + 0.5))) {
                return null;
            }
            search.column = new ChunkPreparation.Column(x, z);
        }
        ChunkPreparation.Column column = search.column;
        ChunkPreparation.Result prepared = chunks.advance(search.worldChunks, column);
        if (prepared == ChunkPreparation.Result.WAITING) {
            return null;
        }
        search.column = null;
        if (prepared != ChunkPreparation.Result.READY) {
            return null;
        }
        int x = column.x;
        int z = column.z;
        if (world.getEnvironment() == World.Environment.NETHER) {
            int roof = Math.min(maxY, Math.min(world.getMaxHeight() - 2, 125));
            if (roof < minY) {
                return null;
            }
            int height = roof - minY + 1;
            int first = random.nextInt(height);
            Location target = new Location(world, x + 0.5, minY, z + 0.5);
            for (int step = 0; step < Math.min(height, NETHER_LEVELS_PER_PROBE); step++) {
                target.setY(minY + (first + step) % height);
                if (safe(target)) {
                    return target;
                }
            }
            return null;
        }
        int y = world.getHighestBlockYAt(x, z);
        if (y < 0 || y + 2 >= world.getMaxHeight()) {
            return null;
        }
        Location target = new Location(world, x + 0.5, y + 1, z + 0.5);
        return safe(target) ? target : null;
    }

    private boolean safe(Location target) {
        World world = target.getWorld();
        int x = target.getBlockX();
        int y = target.getBlockY();
        int z = target.getBlockZ();
        if (y < minY || y > maxY || y + 1 >= world.getMaxHeight() || !world.isChunkLoaded(x >> 4, z >> 4)
                || !world.getWorldBorder().isInside(target)) {
            return false;
        }
        Block floor = world.getBlockAt(x, y - 1, z);
        if (!allowedFloor.contains(floor.getType()) || excludedBiomes.contains(floor.getBiome())
                || !target.getBlock().getType().isAir() || !world.getBlockAt(x, y + 1, z).getType().isAir()) {
            return false;
        }
        for (int nearX = x - 1; nearX <= x + 1; nearX++) {
            for (int nearZ = z - 1; nearZ <= z + 1; nearZ++) {
                if (!world.isChunkLoaded(nearX >> 4, nearZ >> 4)) {
                    return false;
                }
                for (int nearY = y - 1; nearY <= y + 1; nearY++) {
                    Block block = world.getBlockAt(nearX, nearY, nearZ);
                    if (block.isLiquid() || hazards.contains(block.getType()) || waterlogged(block)) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    private static boolean waterlogged(Block block) {
        org.bukkit.block.data.BlockData data = block.getBlockData();
        return data instanceof Waterlogged && ((Waterlogged) data).isWaterlogged();
    }

    private static boolean sameBlock(Location from, Location to) {
        return from.getWorld().equals(to.getWorld()) && from.getBlockX() == to.getBlockX()
                && from.getBlockY() == to.getBlockY() && from.getBlockZ() == to.getBlockZ();
    }

    private String message(String id) {
        String message = getConfig().getString("messages." + id);
        return message == null ? id : message;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (event.getFinalDamage() > 0 && event.getEntity() instanceof Player) {
            cancel((Player) event.getEntity());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (event.getTo() != null && !sameBlock(event.getFrom(), event.getTo())) {
            cancel(event.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        onMove(event);
    }

    private void cancel(Player player) {
        if (searches.remove(player.getUniqueId()) != null) {
            player.sendMessage(message("cancelled"));
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        searches.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDeath(PlayerDeathEvent event) {
        if (!(event instanceof Cancellable) || !((Cancellable) event).isCancelled()) {
            searches.remove(event.getEntity().getUniqueId());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onWorldUnload(WorldUnloadEvent event) {
        searches.values().removeIf(search -> {
            if (!event.getWorld().equals(search.origin.getWorld())) {
                return false;
            }
            Player player = getServer().getPlayer(search.playerId);
            if (player != null) {
                player.sendMessage(message("cancelled"));
            }
            return true;
        });
    }

    @Override
    public void onDisable() {
        if (worker != null) {
            worker.cancel();
        }
        searches.clear();
        cooldowns.clear();
        chunks = null;
    }

    private static final class Search {
        private final UUID playerId;
        private final Location origin;
        private final long start;
        private final long deadline;
        private final ChunkPreparation.Chunks worldChunks;
        private ChunkPreparation.Column column;

        private Search(UUID playerId, Location origin, long start, long deadline) {
            this.playerId = playerId;
            this.origin = origin;
            this.start = start;
            this.deadline = deadline;
            World world = origin.getWorld();
            worldChunks = new ChunkPreparation.Chunks() {
                @Override
                public boolean loaded(int x, int z) {
                    return world.isChunkLoaded(x, z);
                }

                @Override
                public CompletableFuture<?> loadExisting(int x, int z) {
                    return world.getChunkAtAsync(x, z, false);
                }
            };
        }
    }
}
