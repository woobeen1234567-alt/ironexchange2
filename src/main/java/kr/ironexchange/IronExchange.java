package kr.ironexchange;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.ChunkSnapshot;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockGrowEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityInteractEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

public class IronExchange extends JavaPlugin implements CommandExecutor, TabCompleter {

    private static final String PREFIX = "§6[교환] §f";
    private static final List<String> TARGETS = List.of("다이아", "파편", "네더라이트");

    @Override
    public void onEnable() {
        saveDefaultConfig();
        getCommand("교환").setExecutor(this);
        getCommand("교환").setTabCompleter(this);
        new CropFeature(this).start();
        getLogger().info("IronExchange enabled.");
    }

    private Material materialOf(String name) {
        return switch (name) {
            case "다이아" -> Material.DIAMOND;
            case "파편" -> Material.NETHERITE_SCRAP;
            case "네더라이트" -> Material.NETHERITE_INGOT;
            default -> null;
        };
    }

    private int ironCostOf(String name) {
        return switch (name) {
            case "다이아" -> getConfig().getInt("iron-per-diamond", 3);
            case "파편" -> getConfig().getInt("iron-per-scrap", 30);
            case "네더라이트" -> getConfig().getInt("iron-per-netherite", 90);
            default -> 0;
        };
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage("플레이어만 사용할 수 있어요.");
            return true;
        }
        if (args.length == 0) {
            sendHelp(p);
            return true;
        }

        boolean reverse = args[0].equals("철");
        int idx = reverse ? 1 : 0;
        if (args.length <= idx || !TARGETS.contains(args[idx])) {
            sendHelp(p);
            return true;
        }

        String target = args[idx];
        Material mat = materialOf(target);
        int cost = ironCostOf(target);
        String amountArg = args.length > idx + 1 ? args[idx + 1] : "1";

        if (reverse) {
            int have = count(p, mat);
            int amount = parseAmount(amountArg, have);
            if (amount <= 0) { p.sendMessage(PREFIX + "§c개수가 올바르지 않아요."); return true; }
            if (have < amount) { p.sendMessage(PREFIX + "§c" + target + "이(가) 부족해요. (보유 " + have + "개)"); return true; }
            take(p, mat, amount);
            give(p, Material.IRON_INGOT, amount * cost);
            p.sendMessage(PREFIX + target + " §e" + amount + "개§f → 철 §e" + (amount * cost) + "개§f 교환 완료!");
        } else {
            int ironHave = count(p, Material.IRON_INGOT);
            int amount = parseAmount(amountArg, ironHave / cost);
            if (amount <= 0) { p.sendMessage(PREFIX + "§c개수가 올바르지 않거나 철이 부족해요. (필요: 개당 철 " + cost + "개)"); return true; }
            int need = amount * cost;
            if (ironHave < need) { p.sendMessage(PREFIX + "§c철이 부족해요. (필요 " + need + "개 / 보유 " + ironHave + "개)"); return true; }
            take(p, Material.IRON_INGOT, need);
            give(p, mat, amount);
            p.sendMessage(PREFIX + "철 §e" + need + "개§f → " + target + " §e" + amount + "개§f 교환 완료!");
        }
        return true;
    }

    private void sendHelp(Player p) {
        p.sendMessage(PREFIX + "철 교환 사용법");
        p.sendMessage("§7/교환 <다이아|파편|네더라이트> [개수|전체] §f- 철로 교환");
        p.sendMessage("§7/교환 철 <다이아|파편|네더라이트> [개수|전체] §f- 철로 되돌리기");
        p.sendMessage("§8비율: 철 " + ironCostOf("다이아") + "개=다이아 1, 철 " + ironCostOf("파편")
                + "개=파편 1, 철 " + ironCostOf("네더라이트") + "개=네더라이트 1");
    }

    private int parseAmount(String s, int max) {
        if (s.equals("전체") || s.equalsIgnoreCase("all")) return max;
        try { return Integer.parseInt(s); } catch (NumberFormatException e) { return -1; }
    }

    private int count(Player p, Material m) {
        int c = 0;
        for (ItemStack it : p.getInventory().getStorageContents()) {
            if (it != null && it.getType() == m) c += it.getAmount();
        }
        return c;
    }

    private void take(Player p, Material m, int amount) {
        int left = amount;
        ItemStack[] contents = p.getInventory().getStorageContents();
        for (int i = 0; i < contents.length && left > 0; i++) {
            ItemStack it = contents[i];
            if (it == null || it.getType() != m) continue;
            int remove = Math.min(it.getAmount(), left);
            it.setAmount(it.getAmount() - remove);
            if (it.getAmount() <= 0) contents[i] = null;
            left -= remove;
        }
        p.getInventory().setStorageContents(contents);
    }

    private void give(Player p, Material m, int amount) {
        int left = amount;
        while (left > 0) {
            int stack = Math.min(left, m.getMaxStackSize());
            Map<Integer, ItemStack> over = p.getInventory().addItem(new ItemStack(m, stack));
            for (ItemStack rest : over.values()) {
                p.getWorld().dropItemNaturally(p.getLocation(), rest);
            }
            left -= stack;
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command c, String l, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            out.addAll(TARGETS);
            out.add("철");
        } else if (args.length == 2 && args[0].equals("철")) {
            out.addAll(TARGETS);
        } else if ((args.length == 2 && TARGETS.contains(args[0])) || (args.length == 3 && args[0].equals("철"))) {
            out.addAll(List.of("1", "10", "전체"));
        }
        String last = args[args.length - 1];
        out.removeIf(x -> !x.startsWith(last));
        return out;
    }

    static class CropFeature implements Listener {

        private record ChunkKey(UUID world, int x, int z) {}

        private static final List<String> DEFAULT_CROPS = List.of(
                "WHEAT", "CARROTS", "POTATOES", "BEETROOTS", "NETHER_WART",
                "MELON_STEM", "PUMPKIN_STEM", "SWEET_BERRY_BUSH", "COCOA",
                "TORCHFLOWER_CROP", "PITCHER_CROP");

        private final JavaPlugin plugin;
        private final Set<Material> cropTypes = EnumSet.noneOf(Material.class);
        private final Map<ChunkKey, Set<Integer>> crops = new HashMap<>();
        private boolean preventTrample;

        public CropFeature(JavaPlugin plugin) {
            this.plugin = plugin;
        }

        public void start() {
            int seconds = Math.max(1, plugin.getConfig().getInt("crop-growth-seconds", 10));
            preventTrample = plugin.getConfig().getBoolean("prevent-trample", true);

            List<String> names = plugin.getConfig().isList("crops")
                    ? plugin.getConfig().getStringList("crops") : DEFAULT_CROPS;
            for (String n : names) {
                Material m = Material.matchMaterial(n);
                if (m != null) cropTypes.add(m);
            }

            Bukkit.getPluginManager().registerEvents(this, plugin);

            for (World w : Bukkit.getWorlds()) {
                for (Chunk c : w.getLoadedChunks()) scanChunk(c);
            }

            long period = seconds * 20L;
            Bukkit.getScheduler().runTaskTimer(plugin, this::growAll, period, period);
            plugin.getLogger().info("CropFeature: 농작물 " + seconds + "초마다 1단계 성장, 밟기 방지 " + preventTrample);
        }

        private static int pack(int lx, int y, int lz) {
            return (lx << 16) | (lz << 12) | (y + 2048);
        }

        private void growAll() {
            for (Map.Entry<ChunkKey, Set<Integer>> entry : crops.entrySet()) {
                ChunkKey key = entry.getKey();
                World w = Bukkit.getWorld(key.world());
                if (w == null) continue;

                Iterator<Integer> it = entry.getValue().iterator();
                while (it.hasNext()) {
                    int p = it.next();
                    int x = (key.x() << 4) + ((p >> 16) & 15);
                    int z = (key.z() << 4) + ((p >> 12) & 15);
                    int y = (p & 0xFFF) - 2048;

                    Block b = w.getBlockAt(x, y, z);
                    if (!cropTypes.contains(b.getType())) {
                        it.remove();
                        continue;
                    }
                    if (b.getBlockData() instanceof Ageable a && a.getAge() < a.getMaximumAge()) {
                        a.setAge(a.getAge() + 1);
                        b.setBlockData(a, false);
                    }
                }
            }
        }

        private void scanChunk(Chunk chunk) {
            World w = chunk.getWorld();
            ChunkKey key = new ChunkKey(w.getUID(), chunk.getX(), chunk.getZ());
            ChunkSnapshot snap = chunk.getChunkSnapshot();
            int minY = w.getMinHeight();

            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                Set<Integer> found = new HashSet<>();
                for (int x = 0; x < 16; x++) {
                    for (int z = 0; z < 16; z++) {
                        int top = snap.getHighestBlockYAt(x, z);
                        for (int y = minY; y <= top; y++) {
                            if (cropTypes.contains(snap.getBlockType(x, y, z))) {
                                found.add(pack(x, y, z));
                            }
                        }
                    }
                }
                if (found.isEmpty()) return;
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (w.isChunkLoaded(key.x(), key.z())) {
                        crops.computeIfAbsent(key, k -> new HashSet<>()).addAll(found);
                    }
                });
            });
        }

        private void track(Block b) {
            if (!cropTypes.contains(b.getType())) return;
            ChunkKey key = new ChunkKey(b.getWorld().getUID(), b.getX() >> 4, b.getZ() >> 4);
            crops.computeIfAbsent(key, k -> new HashSet<>())
                    .add(pack(b.getX() & 15, b.getY(), b.getZ() & 15));
        }

        @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
        public void onPlace(BlockPlaceEvent e) {
            track(e.getBlockPlaced());
        }

        @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
        public void onGrow(BlockGrowEvent e) {
            track(e.getBlock());
        }

        @EventHandler
        public void onChunkLoad(ChunkLoadEvent e) {
            scanChunk(e.getChunk());
        }

        @EventHandler
        public void onChunkUnload(ChunkUnloadEvent e) {
            Chunk c = e.getChunk();
            crops.remove(new ChunkKey(c.getWorld().getUID(), c.getX(), c.getZ()));
        }

        @EventHandler(ignoreCancelled = true)
        public void onPlayerTrample(PlayerInteractEvent e) {
            if (preventTrample && e.getAction() == Action.PHYSICAL
                    && e.getClickedBlock() != null
                    && e.getClickedBlock().getType() == Material.FARMLAND) {
                e.setCancelled(true);
            }
        }

        @EventHandler(ignoreCancelled = true)
        public void onEntityTrample(EntityInteractEvent e) {
            if (preventTrample && e.getBlock().getType() == Material.FARMLAND) {
                e.setCancelled(true);
            }
        }

        @EventHandler(ignoreCancelled = true)
        public void onFarmlandChange(EntityChangeBlockEvent e) {
            if (preventTrample && e.getBlock().getType() == Material.FARMLAND
                    && e.getTo() == Material.DIRT) {
                e.setCancelled(true);
            }
        }
    }
}
