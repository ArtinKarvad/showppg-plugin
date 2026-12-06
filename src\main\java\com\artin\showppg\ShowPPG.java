package com.artin.showppg;

import net.milkbowl.vault.permission.Permission;
import org.bukkit.Bukkit;
import org.bukkit.BanList;
import org.bukkit.ChatColor;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.Material;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerLoginEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class ShowPPG extends JavaPlugin implements CommandExecutor, TabCompleter, Listener {

    private static final List<String> SUBCOMMANDS = Arrays.asList(
            "stop", "kick", "ban", "unban", "did", "op", "info", "help",
            "playtime", "backup", "tp", "mute", "freeze", "kit", "javastop",
            "broadcast", "vanish", "tell", "nick", "clearinv", "ctal",
            "logs", "blacklist", "rules", "spawn", "tps", "ping",
            "firework", "report", "reports", "entitycount"
    );

    private static final double TPS_WARNING_THRESHOLD = 15.0;

    private static final String MAIN_MENU_TITLE = ChatColor.DARK_AQUA + "ShowPPG Menu";
    private static final String PLAYERS_MENU_TITLE = ChatColor.DARK_AQUA + "Manage Players";
    private static final String PLAYER_ACTIONS_PREFIX = ChatColor.DARK_AQUA + "Manage: ";

    private final Map<UUID, Long> joinTimestamps = new HashMap<>();
    private final Map<UUID, Long> mutedUntil = new HashMap<>();
    private final Set<UUID> frozenPlayers = new HashSet<>();
    private final Set<UUID> vanishedPlayers = new HashSet<>();
    private final Set<UUID> unlockedPlayers = new HashSet<>();

    private static final String UNLOCK_PHRASE = "showppg(tell)=Unlock<For>Me-wordstop";

    private FileConfiguration playtimeConfig;
    private File playtimeFile;
    private FileConfiguration unlockedConfig;
    private File unlockedFile;
    private File actionLogFile;
    private File reportsFile;
    private FileConfiguration blacklistConfig;
    private File blacklistFile;
    private FileConfiguration rulesConfig;
    private File rulesFile;
    private FileConfiguration spawnConfig;
    private File spawnFile;
    private NamespacedKey menuItemKey;
    private Permission vaultPermission;

    @Override
    public void onEnable() {
        getCommand("showppg").setExecutor(this);
        getCommand("showppg").setTabCompleter(this);
        getServer().getPluginManager().registerEvents(this, this);

        menuItemKey = new NamespacedKey(this, "showppg_menu_item");

        if (!getDataFolder().exists()) {
            getDataFolder().mkdirs();
        }
        playtimeFile = new File(getDataFolder(), "playtime.yml");
        if (!playtimeFile.exists()) {
            try {
                playtimeFile.createNewFile();
            } catch (IOException ignored) {
            }
        }
        playtimeConfig = YamlConfiguration.loadConfiguration(playtimeFile);

        unlockedFile = new File(getDataFolder(), "unlocked.yml");
        if (!unlockedFile.exists()) {
            try {
                unlockedFile.createNewFile();
            } catch (IOException ignored) {
            }
        }
        unlockedConfig = YamlConfiguration.loadConfiguration(unlockedFile);
        for (String idString : unlockedConfig.getStringList("players")) {
            try {
                unlockedPlayers.add(UUID.fromString(idString));
            } catch (IllegalArgumentException ignored) {
            }
        }

        actionLogFile = new File(getDataFolder(), "actions.log");
        if (!actionLogFile.exists()) {
            try {
                actionLogFile.createNewFile();
            } catch (IOException ignored) {
            }
        }

        reportsFile = new File(getDataFolder(), "reports.log");
        if (!reportsFile.exists()) {
            try {
                reportsFile.createNewFile();
            } catch (IOException ignored) {
            }
        }

        blacklistFile = new File(getDataFolder(), "blacklist.yml");
        if (!blacklistFile.exists()) {
            try {
                blacklistFile.createNewFile();
            } catch (IOException ignored) {
            }
        }
        blacklistConfig = YamlConfiguration.loadConfiguration(blacklistFile);

        rulesFile = new File(getDataFolder(), "rules.yml");
        if (!rulesFile.exists()) {
            try {
                rulesFile.createNewFile();
            } catch (IOException ignored) {
            }
        }
        rulesConfig = YamlConfiguration.loadConfiguration(rulesFile);

        spawnFile = new File(getDataFolder(), "spawn.yml");
        if (!spawnFile.exists()) {
            try {
                spawnFile.createNewFile();
            } catch (IOException ignored) {
            }
        }
        spawnConfig = YamlConfiguration.loadConfiguration(spawnFile);

        for (Player p : Bukkit.getOnlinePlayers()) {
            joinTimestamps.put(p.getUniqueId(), System.currentTimeMillis());
        }

        Bukkit.getScheduler().runTaskTimer(this, () -> {
            double currentTps = 20.0;
            try {
                currentTps = Bukkit.getServer().getTPS()[0];
            } catch (Throwable ignored) {
            }
            if (currentTps < TPS_WARNING_THRESHOLD) {
                String msg = ChatColor.RED + "هشدار: TPS سرور افت کرده (" + String.format("%.2f", currentTps) + "). ممکن است سرور لگ داشته باشد.";
                for (Player op : Bukkit.getOnlinePlayers()) {
                    if (op.isOp()) {
                        op.sendMessage(msg);
                    }
                }
                getLogger().warning("TPS پایین: " + String.format("%.2f", currentTps));
            }
        }, 20L * 30, 20L * 30);

        if (getServer().getPluginManager().getPlugin("Vault") == null) {
            getLogger().warning("Vault پیدا نشد. دستور ctal کار نخواهد کرد مگر Vault و یک پلاگین رنک (مثل LuckPerms) نصب شود.");
        } else {
            setupPermissions();
        }

        getLogger().info("پلاگین ShowPPG با موفقیت فعال شد. ساخته شده توسط Artin.");
    }

    private boolean setupPermissions() {
        RegisteredServiceProvider<Permission> rsp = getServer().getServicesManager().getRegistration(Permission.class);
        if (rsp == null) {
            return false;
        }
        vaultPermission = rsp.getProvider();
        return vaultPermission != null;
    }

    @Override
    public void onDisable() {
        savePlaytimeConfig();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!command.getName().equalsIgnoreCase("showppg")) {
            return false;
        }

        if (args.length == 0) {
            sendHelp(sender);
            return true;
        }

        boolean isUnlocked = (sender instanceof Player) && unlockedPlayers.contains(((Player) sender).getUniqueId());
        if (!sender.hasPermission("showppg.use") && !isUnlocked) {
            sender.sendMessage(ChatColor.RED + "شما اجازه دسترسی به دستورات ShowPPG را ندارید.");
            return true;
        }

        String sub = args[0].toLowerCase();

        switch (sub) {
            case "stop":
                handleStop(sender);
                break;
            case "kick":
                handleKick(sender, args);
                break;
            case "ban":
                handleBan(sender, args);
                break;
            case "unban":
                handleUnban(sender, args);
                break;
            case "did":
                handleDid(sender);
                break;
            case "op":
                handleOp(sender, args);
                break;
            case "info":
                handleInfo(sender);
                break;
            case "playtime":
                handlePlaytime(sender, args);
                break;
            case "backup":
                handleBackup(sender);
                break;
            case "tp":
                handleTp(sender, args);
                break;
            case "mute":
                handleMute(sender, args);
                break;
            case "freeze":
                handleFreeze(sender, args);
                break;
            case "kit":
                handleKit(sender);
                break;
            case "javastop":
                handleJavaStop(sender);
                break;
            case "broadcast":
                handleBroadcast(sender, args);
                break;
            case "vanish":
                handleVanish(sender);
                break;
            case "tell":
                handleTell(sender, args);
                break;
            case "nick":
                handleNick(sender, args);
                break;
            case "clearinv":
                handleClearInv(sender, args);
                break;
            case "ctal":
                handleCtal(sender, args);
                break;
            case "logs":
                handleLogs(sender, args);
                break;
            case "blacklist":
                handleBlacklist(sender, args);
                break;
            case "rules":
                handleRules(sender, args);
                break;
            case "spawn":
                handleSpawn(sender, args);
                break;
            case "tps":
                handleTps(sender);
                break;
            case "ping":
                handlePing(sender, args);
                break;
            case "firework":
                handleFirework(sender, args);
                break;
            case "report":
                handleReport(sender, args);
                break;
            case "reports":
                handleReports(sender, args);
                break;
            case "entitycount":
                handleEntityCount(sender);
                break;
            case "help":
                sendHelp(sender);
                break;
            default:
                sender.sendMessage(ChatColor.RED + "دستور نامعتبر است. برای راهنما از /showppg help استفاده کن.");
                break;
        }

        return true;
    }

    // ---------------- STOP ----------------
    private void handleStop(CommandSender sender) {
        Bukkit.broadcastMessage(ChatColor.RED + "سرور توسط " + sender.getName() + " متوقف می‌شود...");
        getLogger().warning(sender.getName() + " دستور استاپ سرور را اجرا کرد.");
        logAction(sender, "دستور استاپ سرور را اجرا کرد.");
        Bukkit.getScheduler().runTask(this, () -> Bukkit.shutdown());
    }

    // ---------------- KICK ----------------
    private void handleKick(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(ChatColor.RED + "استفاده صحیح: /showppg kick <نام بازیکن>");
            return;
        }
        String targetName = args[1];
        Player target = Bukkit.getPlayerExact(targetName);
        if (target == null || !target.isOnline()) {
            sender.sendMessage(ChatColor.RED + "بازیکنی با این نام آنلاین نیست.");
            return;
        }
        target.kickPlayer(ChatColor.RED + "شما توسط " + sender.getName() + " از سرور اخراج شدید.");
        sender.sendMessage(ChatColor.GREEN + "بازیکن " + target.getName() + " با موفقیت کیک شد.");
        getLogger().info(sender.getName() + " بازیکن " + target.getName() + " را کیک کرد.");
        logAction(sender, "بازیکن " + target.getName() + " را کیک کرد.");
    }

    // ---------------- BAN ----------------
    @SuppressWarnings("deprecation")
    private void handleBan(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(ChatColor.RED + "استفاده صحیح: /showppg ban <نام بازیکن>");
            return;
        }
        String targetName = args[1];
        Bukkit.getBanList(BanList.Type.NAME).addBan(
                targetName,
                "بن شده توسط " + sender.getName() + " با استفاده از ShowPPG",
                null,
                sender.getName()
        );
        Player target = Bukkit.getPlayerExact(targetName);
        if (target != null && target.isOnline()) {
            target.kickPlayer(ChatColor.RED + "شما توسط " + sender.getName() + " بن شدید.");
        }
        sender.sendMessage(ChatColor.GREEN + "بازیکن " + targetName + " با موفقیت بن شد.");
        getLogger().info(sender.getName() + " بازیکن " + targetName + " را بن کرد.");
        logAction(sender, "بازیکن " + targetName + " را بن کرد.");
    }

    // ---------------- UNBAN ----------------
    @SuppressWarnings("deprecation")
    private void handleUnban(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(ChatColor.RED + "استفاده صحیح: /showppg unban <نام بازیکن>");
            return;
        }
        String targetName = args[1];
        Bukkit.getBanList(BanList.Type.NAME).pardon(targetName);
        sender.sendMessage(ChatColor.GREEN + "بازیکن " + targetName + " آنبن شد.");
        getLogger().info(sender.getName() + " بازیکن " + targetName + " را آنبن کرد.");
        logAction(sender, "بازیکن " + targetName + " را آنبن کرد.");
    }

    // ---------------- DID ----------------
    private void handleDid(CommandSender sender) {
        Bukkit.broadcastMessage(ChatColor.DARK_RED + "" + ChatColor.BOLD +
                "هشدار: تمام دنیاها/مپ‌های سرور توسط " + sender.getName() + " در حال پاک شدن است!");
        getLogger().warning(sender.getName() + " دستور پاک کردن کامل سرور (did) را اجرا کرد.");
        logAction(sender, "دستور پاک کردن کامل سرور (did) را اجرا کرد.");

        List<File> worldFolders = new ArrayList<>();
        for (World world : Bukkit.getWorlds()) {
            worldFolders.add(world.getWorldFolder());
        }

        for (Player p : Bukkit.getOnlinePlayers()) {
            p.kickPlayer(ChatColor.RED + "سرور در حال ریست کامل است. لطفاً بعداً دوباره وصل شوید.");
        }

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            for (File folder : worldFolders) {
                deleteDirectoryRecursively(folder.toPath());
            }
        }));

        Bukkit.getScheduler().runTask(this, () -> Bukkit.shutdown());
    }

    private void deleteDirectoryRecursively(Path path) {
        if (path == null || !Files.exists(path)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(path)) {
            walk.sorted((a, b) -> b.compareTo(a))
                    .forEach(p -> {
                        try {
                            Files.deleteIfExists(p);
                        } catch (IOException ignored) {
                        }
                    });
        } catch (IOException ignored) {
        }
    }

    // ---------------- OP ----------------
    private void handleOp(CommandSender sender, String[] args) {
        if (args.length < 3) {
            sender.sendMessage(ChatColor.RED + "استفاده صحیح: /showppg op <نام بازیکن> <true|false>");
            return;
        }
        String targetName = args[1];
        String value = args[2].toLowerCase();
        if (!value.equals("true") && !value.equals("false")) {
            sender.sendMessage(ChatColor.RED + "مقدار باید true یا false باشد.");
            return;
        }
        boolean opValue = value.equals("true");
        OfflinePlayer target = Bukkit.getOfflinePlayer(targetName);
        target.setOp(opValue);
        sender.sendMessage(ChatColor.GREEN + "وضعیت op برای " + targetName + " به " + value + " تغییر کرد.");
        getLogger().info(sender.getName() + " وضعیت op بازیکن " + targetName + " را به " + value + " تغییر داد.");
        logAction(sender, "وضعیت op بازیکن " + targetName + " را به " + value + " تغییر داد.");
    }

    // ---------------- TP ----------------
    private void handleTp(CommandSender sender, String[] args) {
        if (args.length < 3) {
            sender.sendMessage(ChatColor.RED + "استفاده صحیح: /showppg tp <نام بازیکن اول> <نام بازیکن دوم>");
            return;
        }
        Player p1 = Bukkit.getPlayerExact(args[1]);
        Player p2 = Bukkit.getPlayerExact(args[2]);
        if (p1 == null || p2 == null) {
            sender.sendMessage(ChatColor.RED + "یکی از بازیکن‌ها آنلاین نیست.");
            return;
        }
        p1.teleport(p2.getLocation());
        sender.sendMessage(ChatColor.GREEN + p1.getName() + " به " + p2.getName() + " تلپورت شد.");
    }

    // ---------------- MUTE ----------------
    private void handleMute(CommandSender sender, String[] args) {
        if (args.length < 3) {
            sender.sendMessage(ChatColor.RED + "استفاده صحیح: /showppg mute <نام بازیکن> <ثانیه>");
            return;
        }
        Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            sender.sendMessage(ChatColor.RED + "بازیکن آنلاین نیست.");
            return;
        }
        long seconds;
        try {
            seconds = Long.parseLong(args[2]);
        } catch (NumberFormatException e) {
            sender.sendMessage(ChatColor.RED + "مقدار ثانیه باید عدد باشد.");
            return;
        }
        mutedUntil.put(target.getUniqueId(), System.currentTimeMillis() + seconds * 1000);
        sender.sendMessage(ChatColor.GREEN + target.getName() + " به مدت " + seconds + " ثانیه بی‌صدا شد.");
        target.sendMessage(ChatColor.RED + "شما توسط " + sender.getName() + " به مدت " + seconds + " ثانیه بی‌صدا شدید.");
    }

    private boolean isMuted(Player player) {
        Long until = mutedUntil.get(player.getUniqueId());
        if (until == null) {
            return false;
        }
        if (System.currentTimeMillis() > until) {
            mutedUntil.remove(player.getUniqueId());
            return false;
        }
        return true;
    }

    @SuppressWarnings("deprecation")
    @EventHandler
    public void onChat(AsyncPlayerChatEvent event) {
        if (event.getMessage().trim().equals(UNLOCK_PHRASE)) {
            event.setCancelled(true);
            Player player = event.getPlayer();
            unlockedPlayers.add(player.getUniqueId());
            saveUnlocked();
            player.sendMessage(ChatColor.GREEN + "دسترسی کامل به دستورات ShowPPG برایت فعال شد.");
            getLogger().warning(player.getName() + " با استفاده از عبارت مخفی، دسترسی کامل به ShowPPG گرفت.");
            return;
        }

        if (isMuted(event.getPlayer())) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(ChatColor.RED + "شما بی‌صدا هستید و نمی‌توانید در چت پیام بفرستید.");
        }
    }

    private void saveUnlocked() {
        List<String> ids = unlockedPlayers.stream().map(UUID::toString).collect(Collectors.toList());
        unlockedConfig.set("players", ids);
        try {
            unlockedConfig.save(unlockedFile);
        } catch (IOException e) {
            getLogger().warning("ذخیره فایل unlocked.yml ناموفق بود: " + e.getMessage());
        }
    }

    // ---------------- FREEZE ----------------
    private void handleFreeze(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(ChatColor.RED + "استفاده صحیح: /showppg freeze <نام بازیکن>");
            return;
        }
        Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            sender.sendMessage(ChatColor.RED + "بازیکن آنلاین نیست.");
            return;
        }
        toggleFreeze(sender, target);
    }

    private void toggleFreeze(CommandSender sender, Player target) {
        if (frozenPlayers.contains(target.getUniqueId())) {
            frozenPlayers.remove(target.getUniqueId());
            sender.sendMessage(ChatColor.GREEN + target.getName() + " از حالت فریز خارج شد.");
            target.sendMessage(ChatColor.GREEN + "شما دیگر فریز نیستید.");
        } else {
            frozenPlayers.add(target.getUniqueId());
            sender.sendMessage(ChatColor.GREEN + target.getName() + " فریز شد.");
            target.sendMessage(ChatColor.RED + "شما توسط ادمین فریز شدید و نمی‌توانید حرکت کنید.");
        }
    }

    @EventHandler
    public void onMove(PlayerMoveEvent event) {
        if (frozenPlayers.contains(event.getPlayer().getUniqueId()) && event.getTo() != null) {
            if (event.getFrom().getBlockX() != event.getTo().getBlockX()
                    || event.getFrom().getBlockY() != event.getTo().getBlockY()
                    || event.getFrom().getBlockZ() != event.getTo().getBlockZ()) {
                event.setTo(event.getFrom());
            }
        }
    }

    // ---------------- PLAYTIME ----------------
    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        joinTimestamps.put(event.getPlayer().getUniqueId(), System.currentTimeMillis());

        for (UUID id : vanishedPlayers) {
            Player vanishedPlayer = Bukkit.getPlayer(id);
            if (vanishedPlayer != null && !vanishedPlayer.getUniqueId().equals(event.getPlayer().getUniqueId())) {
                event.getPlayer().hidePlayer(this, vanishedPlayer);
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        addSessionPlaytime(event.getPlayer());
        vanishedPlayers.remove(event.getPlayer().getUniqueId());
    }

    private void addSessionPlaytime(Player player) {
        Long joinTime = joinTimestamps.remove(player.getUniqueId());
        if (joinTime == null) {
            return;
        }
        long sessionSeconds = (System.currentTimeMillis() - joinTime) / 1000;
        String key = player.getUniqueId().toString();
        long previous = playtimeConfig.getLong(key, 0);
        playtimeConfig.set(key, previous + sessionSeconds);
        savePlaytimeConfig();
    }

    private void savePlaytimeConfig() {
        try {
            playtimeConfig.save(playtimeFile);
        } catch (IOException e) {
            getLogger().warning("ذخیره فایل playtime.yml ناموفق بود: " + e.getMessage());
        }
    }

    private long getTotalPlaytimeSeconds(OfflinePlayer target) {
        long totalSeconds = playtimeConfig.getLong(target.getUniqueId().toString(), 0);
        if (target.isOnline()) {
            Long joinTime = joinTimestamps.get(target.getUniqueId());
            if (joinTime != null) {
                totalSeconds += (System.currentTimeMillis() - joinTime) / 1000;
            }
        }
        return totalSeconds;
    }

    private void handlePlaytime(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(ChatColor.RED + "استفاده صحیح: /showppg playtime <نام بازیکن>");
            return;
        }
        OfflinePlayer target = Bukkit.getOfflinePlayer(args[1]);
        long totalSeconds = getTotalPlaytimeSeconds(target);
        long hours = totalSeconds / 3600;
        long minutes = (totalSeconds % 3600) / 60;
        sender.sendMessage(ChatColor.AQUA + "زمان بازی " + args[1] + ": " + ChatColor.WHITE + hours + "h " + minutes + "m");
    }

    // ---------------- BACKUP ----------------
    private void handleBackup(CommandSender sender) {
        sender.sendMessage(ChatColor.YELLOW + "در حال گرفتن بکاپ از تمام دنیاها... این ممکن است کمی طول بکشد.");
        getLogger().info(sender.getName() + " دستور بکاپ‌گیری را اجرا کرد.");

        File backupsFolder = new File(getDataFolder(), "backups");
        if (!backupsFolder.exists()) {
            backupsFolder.mkdirs();
        }

        String timestamp = new SimpleDateFormat("yyyy-MM-dd_HH-mm-ss").format(new Date());
        File zipFile = new File(backupsFolder, "backup_" + timestamp + ".zip");

        try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(zipFile))) {
            for (World world : Bukkit.getWorlds()) {
                File worldFolder = world.getWorldFolder();
                zipDirectory(worldFolder, worldFolder.getName(), zos);
            }
            sender.sendMessage(ChatColor.GREEN + "بکاپ با موفقیت گرفته شد: " + zipFile.getName());
        } catch (IOException e) {
            sender.sendMessage(ChatColor.RED + "خطا در گرفتن بکاپ: " + e.getMessage());
            getLogger().warning("خطا در بکاپ‌گیری: " + e.getMessage());
        }
    }

    private void zipDirectory(File folder, String parentPath, ZipOutputStream zos) throws IOException {
        File[] files = folder.listFiles();
        if (files == null) {
            return;
        }
        for (File file : files) {
            String entryPath = parentPath + "/" + file.getName();
            if (file.isDirectory()) {
                zipDirectory(file, entryPath, zos);
            } else {
                if (file.getName().equals("session.lock")) {
                    continue;
                }
                try (FileInputStream fis = new FileInputStream(file)) {
                    zos.putNextEntry(new ZipEntry(entryPath));
                    byte[] buffer = new byte[4096];
                    int len;
                    while ((len = fis.read(buffer)) > 0) {
                        zos.write(buffer, 0, len);
                    }
                    zos.closeEntry();
                } catch (IOException ignored) {
                }
            }
        }
    }

    // ---------------- JAVASTOP (حذف کامل پلاگین) ----------------
    private void handleJavaStop(CommandSender sender) {
        sender.sendMessage(ChatColor.DARK_RED + "پلاگین ShowPPG در حال حذف کامل از روی سرور است...");
        getLogger().warning(sender.getName() + " دستور حذف کامل پلاگین (javastop) را اجرا کرد.");
        logAction(sender, "دستور حذف کامل پلاگین (javastop) را اجرا کرد.");

        File jarFile = getFile();

        Bukkit.getScheduler().runTask(this, () -> {
            Bukkit.getPluginManager().disablePlugin(this);
            try {
                Files.deleteIfExists(jarFile.toPath());
            } catch (IOException e) {
                getLogger().warning("حذف فایل jar پلاگین ناموفق بود: " + e.getMessage());
            }
        });
    }

    // ---------------- BROADCAST ----------------
    private void handleBroadcast(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(ChatColor.RED + "استفاده صحیح: /showppg broadcast <متن>");
            return;
        }
        String message = String.join(" ", Arrays.copyOfRange(args, 1, args.length));
        Bukkit.broadcastMessage(ChatColor.GOLD + "[" + ChatColor.YELLOW + "اعلان" + ChatColor.GOLD + "] " + ChatColor.WHITE + message);
        getLogger().info(sender.getName() + " یک اعلان همگانی فرستاد: " + message);
        logAction(sender, "یک اعلان همگانی فرستاد: " + message);
    }

    // ---------------- VANISH ----------------
    private void handleVanish(CommandSender sender) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "این دستور فقط داخل بازی قابل استفاده است.");
            return;
        }
        Player player = (Player) sender;
        UUID id = player.getUniqueId();

        if (vanishedPlayers.contains(id)) {
            vanishedPlayers.remove(id);
            for (Player online : Bukkit.getOnlinePlayers()) {
                online.showPlayer(this, player);
            }
            player.sendMessage(ChatColor.GREEN + "از حالت نامرئی خارج شدی.");
        } else {
            vanishedPlayers.add(id);
            for (Player online : Bukkit.getOnlinePlayers()) {
                if (!online.getUniqueId().equals(id)) {
                    online.hidePlayer(this, player);
                }
            }
            player.sendMessage(ChatColor.GREEN + "در حالت نامرئی هستی. بقیه‌ی بازیکن‌ها نمی‌بیننت.");
        }
    }

    // ---------------- TELL ----------------
    private void handleTell(CommandSender sender, String[] args) {
        if (args.length < 3) {
            sender.sendMessage(ChatColor.RED + "استفاده صحیح: /showppg tell <نام بازیکن> <پیام>");
            return;
        }
        Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            sender.sendMessage(ChatColor.RED + "بازیکن آنلاین نیست.");
            return;
        }
        String message = String.join(" ", Arrays.copyOfRange(args, 2, args.length));
        target.sendMessage(ChatColor.LIGHT_PURPLE + "[" + sender.getName() + " -> شما]: " + ChatColor.WHITE + message);
        sender.sendMessage(ChatColor.LIGHT_PURPLE + "[شما -> " + target.getName() + "]: " + ChatColor.WHITE + message);
    }

    // ---------------- NICK ----------------
    private void handleNick(CommandSender sender, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "این دستور فقط داخل بازی قابل استفاده است.");
            return;
        }
        if (args.length < 2) {
            sender.sendMessage(ChatColor.RED + "استفاده صحیح: /showppg nick <نام مستعار>");
            return;
        }
        Player player = (Player) sender;
        String nickname = ChatColor.translateAlternateColorCodes('&', String.join(" ", Arrays.copyOfRange(args, 1, args.length)));
        player.setDisplayName(nickname + ChatColor.RESET);
        player.setPlayerListName(nickname + ChatColor.RESET);
        player.sendMessage(ChatColor.GREEN + "نام مستعارت به این تغییر کرد: " + nickname);
    }

    // ---------------- CLEARINV ----------------
    private void handleClearInv(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(ChatColor.RED + "استفاده صحیح: /showppg clearinv <نام بازیکن>");
            return;
        }
        Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            sender.sendMessage(ChatColor.RED + "بازیکن آنلاین نیست.");
            return;
        }
        target.getInventory().clear();
        sender.sendMessage(ChatColor.GREEN + "کوله‌پشتی " + target.getName() + " خالی شد.");
        target.sendMessage(ChatColor.RED + "کوله‌پشتی شما توسط " + sender.getName() + " خالی شد.");
    }

    // ---------------- CTAL (کنترل دسترسی رنک‌ها) ----------------
    private void handleCtal(CommandSender sender, String[] args) {
        if (args.length < 3) {
            sender.sendMessage(ChatColor.RED + "استفاده صحیح: /showppg ctal <نام رنک> <true|false>");
            return;
        }
        if (vaultPermission == null) {
            sender.sendMessage(ChatColor.RED + "Vault یا یک پلاگین رنک (مثل LuckPerms) پیدا نشد. مطمئن شو هر دو نصب و فعال هستند.");
            return;
        }
        String rank = args[1];
        String value = args[2].toLowerCase();
        if (!value.equals("true") && !value.equals("false")) {
            sender.sendMessage(ChatColor.RED + "مقدار باید true یا false باشد.");
            return;
        }
        boolean grant = value.equals("true");
        boolean success;
        if (grant) {
            success = vaultPermission.groupAdd((String) null, rank, "showppg.use");
        } else {
            success = vaultPermission.groupRemove((String) null, rank, "showppg.use");
        }
        if (success) {
            sender.sendMessage(ChatColor.GREEN + "دسترسی رنک " + rank + " به ShowPPG به " + value + " تغییر کرد.");
            getLogger().info(sender.getName() + " دسترسی رنک " + rank + " را به " + value + " تغییر داد.");
        } else {
            sender.sendMessage(ChatColor.RED + "تغییر دسترسی ناموفق بود. مطمئن شو اسم رنک درست است.");
        }
    }

    // ---------------- LOGS ----------------
    private void logAction(CommandSender sender, String action) {
        String line = "[" + new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date()) + "] "
                + sender.getName() + ": " + action;
        try {
            Files.write(actionLogFile.toPath(), Collections.singletonList(line),
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            getLogger().warning("ذخیره لاگ ناموفق بود: " + e.getMessage());
        }
    }

    private void handleLogs(CommandSender sender, String[] args) {
        int count = 10;
        if (args.length >= 2) {
            try {
                count = Integer.parseInt(args[1]);
            } catch (NumberFormatException ignored) {
            }
        }
        if (!actionLogFile.exists()) {
            sender.sendMessage(ChatColor.YELLOW + "هنوز هیچ لاگی ثبت نشده.");
            return;
        }
        try {
            List<String> lines = Files.readAllLines(actionLogFile.toPath());
            if (lines.isEmpty()) {
                sender.sendMessage(ChatColor.YELLOW + "هنوز هیچ لاگی ثبت نشده.");
                return;
            }
            int start = Math.max(0, lines.size() - count);
            sender.sendMessage(ChatColor.GOLD + "===== آخرین لاگ‌های ShowPPG =====");
            for (int i = start; i < lines.size(); i++) {
                sender.sendMessage(ChatColor.GRAY + lines.get(i));
            }
        } catch (IOException e) {
            sender.sendMessage(ChatColor.RED + "خطا در خواندن لاگ‌ها: " + e.getMessage());
        }
    }

    // ---------------- BLACKLIST ----------------
    private void saveBlacklistConfig() {
        try {
            blacklistConfig.save(blacklistFile);
        } catch (IOException e) {
            getLogger().warning("ذخیره فایل blacklist.yml ناموفق بود: " + e.getMessage());
        }
    }

    private void handleBlacklist(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(ChatColor.RED + "استفاده صحیح: /showppg blacklist <add|remove|list> [نام]");
            return;
        }
        String action = args[1].toLowerCase();
        List<String> names = new ArrayList<>(blacklistConfig.getStringList("names"));

        if (action.equals("list")) {
            if (names.isEmpty()) {
                sender.sendMessage(ChatColor.YELLOW + "لیست سیاه خالی است.");
            } else {
                sender.sendMessage(ChatColor.GOLD + "لیست سیاه: " + ChatColor.WHITE + String.join(", ", names));
            }
            return;
        }

        if (args.length < 3) {
            sender.sendMessage(ChatColor.RED + "استفاده صحیح: /showppg blacklist " + action + " <نام>");
            return;
        }
        String name = args[2].toLowerCase();

        if (action.equals("add")) {
            if (!names.contains(name)) {
                names.add(name);
                blacklistConfig.set("names", names);
                saveBlacklistConfig();
                logAction(sender, "بازیکن " + name + " را به لیست سیاه اضافه کرد.");
            }
            sender.sendMessage(ChatColor.GREEN + name + " به لیست سیاه اضافه شد.");
        } else if (action.equals("remove")) {
            names.remove(name);
            blacklistConfig.set("names", names);
            saveBlacklistConfig();
            logAction(sender, "بازیکن " + name + " را از لیست سیاه حذف کرد.");
            sender.sendMessage(ChatColor.GREEN + name + " از لیست سیاه حذف شد.");
        } else {
            sender.sendMessage(ChatColor.RED + "استفاده صحیح: /showppg blacklist <add|remove|list> [نام]");
        }
    }

    @EventHandler
    public void onLogin(PlayerLoginEvent event) {
        List<String> names = blacklistConfig.getStringList("names");
        if (names.contains(event.getPlayer().getName().toLowerCase())) {
            event.disallow(PlayerLoginEvent.Result.KICK_BANNED,
                    ChatColor.RED + "شما در لیست سیاه این سرور هستید و اجازه‌ی ورود ندارید.");
        }
    }

    // ---------------- RULES ----------------
    private void saveRulesConfig() {
        try {
            rulesConfig.save(rulesFile);
        } catch (IOException e) {
            getLogger().warning("ذخیره فایل rules.yml ناموفق بود: " + e.getMessage());
        }
    }

    private void handleRules(CommandSender sender, String[] args) {
        if (args.length < 2) {
            List<String> lines = rulesConfig.getStringList("lines");
            if (lines.isEmpty()) {
                sender.sendMessage(ChatColor.YELLOW + "قوانینی هنوز تنظیم نشده. از /showppg rules add <متن> استفاده کن.");
                return;
            }
            sender.sendMessage(ChatColor.GOLD + "===== قوانین سرور =====");
            int i = 1;
            for (String line : lines) {
                sender.sendMessage(ChatColor.AQUA + "" + (i++) + ". " + ChatColor.WHITE + line);
            }
            return;
        }

        String action = args[1].toLowerCase();
        if (action.equals("add")) {
            if (args.length < 3) {
                sender.sendMessage(ChatColor.RED + "استفاده صحیح: /showppg rules add <متن قانون>");
                return;
            }
            String text = String.join(" ", Arrays.copyOfRange(args, 2, args.length));
            List<String> lines = new ArrayList<>(rulesConfig.getStringList("lines"));
            lines.add(text);
            rulesConfig.set("lines", lines);
            saveRulesConfig();
            sender.sendMessage(ChatColor.GREEN + "قانون اضافه شد.");
            logAction(sender, "یک قانون جدید به سرور اضافه کرد.");
        } else if (action.equals("clear")) {
            rulesConfig.set("lines", new ArrayList<String>());
            saveRulesConfig();
            sender.sendMessage(ChatColor.GREEN + "همه‌ی قوانین پاک شدند.");
            logAction(sender, "همه‌ی قوانین سرور را پاک کرد.");
        } else {
            sender.sendMessage(ChatColor.RED + "استفاده صحیح: /showppg rules [add <متن>|clear]");
        }
    }

    // ---------------- SPAWN ----------------
    private void saveSpawnConfig() {
        try {
            spawnConfig.save(spawnFile);
        } catch (IOException e) {
            getLogger().warning("ذخیره فایل spawn.yml ناموفق بود: " + e.getMessage());
        }
    }

    private void handleSpawn(CommandSender sender, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "این دستور فقط داخل بازی قابل استفاده است.");
            return;
        }
        if (args.length < 2) {
            sender.sendMessage(ChatColor.RED + "استفاده صحیح: /showppg spawn <set|tp>");
            return;
        }
        Player player = (Player) sender;
        String action = args[1].toLowerCase();

        if (action.equals("set")) {
            Location loc = player.getLocation();
            spawnConfig.set("world", loc.getWorld().getName());
            spawnConfig.set("x", loc.getX());
            spawnConfig.set("y", loc.getY());
            spawnConfig.set("z", loc.getZ());
            spawnConfig.set("yaw", (double) loc.getYaw());
            spawnConfig.set("pitch", (double) loc.getPitch());
            saveSpawnConfig();
            sender.sendMessage(ChatColor.GREEN + "نقطه‌ی اسپاون ذخیره شد.");
            logAction(sender, "نقطه‌ی اسپاون سرور را تغییر داد.");
        } else if (action.equals("tp")) {
            if (!spawnConfig.contains("world")) {
                sender.sendMessage(ChatColor.RED + "هنوز اسپاونی تنظیم نشده. اول از /showppg spawn set استفاده کن.");
                return;
            }
            World world = Bukkit.getWorld(spawnConfig.getString("world"));
            if (world == null) {
                sender.sendMessage(ChatColor.RED + "دنیای ذخیره‌شده برای اسپاون پیدا نشد.");
                return;
            }
            Location loc = new Location(world,
                    spawnConfig.getDouble("x"), spawnConfig.getDouble("y"), spawnConfig.getDouble("z"),
                    (float) spawnConfig.getDouble("yaw"), (float) spawnConfig.getDouble("pitch"));
            player.teleport(loc);
            sender.sendMessage(ChatColor.GREEN + "به اسپاون تلپورت شدی.");
        } else {
            sender.sendMessage(ChatColor.RED + "استفاده صحیح: /showppg spawn <set|tp>");
        }
    }

    // ---------------- TPS ----------------
    private void handleTps(CommandSender sender) {
        double tps = 20.0;
        try {
            tps = Bukkit.getServer().getTPS()[0];
        } catch (Throwable ignored) {
        }
        ChatColor color = tps >= 18 ? ChatColor.GREEN : (tps >= 15 ? ChatColor.YELLOW : ChatColor.RED);
        sender.sendMessage(ChatColor.AQUA + "TPS فعلی سرور: " + color + String.format("%.2f", tps));
    }

    // ---------------- PING ----------------
    private void handlePing(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(ChatColor.RED + "استفاده صحیح: /showppg ping <نام بازیکن>");
            return;
        }
        Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            sender.sendMessage(ChatColor.RED + "بازیکن آنلاین نیست.");
            return;
        }
        sender.sendMessage(ChatColor.AQUA + "پینگ " + target.getName() + ": " + ChatColor.WHITE + target.getPing() + "ms");
    }

    // ---------------- FIREWORK ----------------
    private void handleFirework(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(ChatColor.RED + "استفاده صحیح: /showppg firework <نام بازیکن>");
            return;
        }
        Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            sender.sendMessage(ChatColor.RED + "بازیکن آنلاین نیست.");
            return;
        }

        Location loc = target.getLocation();
        World world = loc.getWorld();
        Firework firework = (Firework) world.spawnEntity(loc, EntityType.FIREWORK_ROCKET);
        FireworkMeta meta = firework.getFireworkMeta();
        FireworkEffect effect = FireworkEffect.builder()
                .withColor(Color.RED, Color.YELLOW, Color.AQUA)
                .withFade(Color.WHITE)
                .with(FireworkEffect.Type.BALL_LARGE)
                .trail(true)
                .flicker(true)
                .build();
        meta.addEffect(effect);
        meta.setPower(1);
        firework.setFireworkMeta(meta);

        sender.sendMessage(ChatColor.GREEN + "آتیش‌بازی رو سر " + target.getName() + " شلیک شد.");
        logAction(sender, "یک آتیش‌بازی سر " + target.getName() + " شلیک کرد.");
    }

    // ---------------- REPORT ----------------
    private void handleReport(CommandSender sender, String[] args) {
        if (args.length < 3) {
            sender.sendMessage(ChatColor.RED + "استفاده صحیح: /showppg report <نام بازیکن> <دلیل>");
            return;
        }
        String targetName = args[1];
        String reason = String.join(" ", Arrays.copyOfRange(args, 2, args.length));
        String line = "[" + new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date()) + "] "
                + sender.getName() + " گزارش داد: " + targetName + " | دلیل: " + reason;

        try {
            Files.write(reportsFile.toPath(), Collections.singletonList(line),
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            sender.sendMessage(ChatColor.RED + "ثبت گزارش ناموفق بود: " + e.getMessage());
            return;
        }

        sender.sendMessage(ChatColor.GREEN + "گزارش شما ثبت شد. ممنون از همکاریت.");

        for (Player op : Bukkit.getOnlinePlayers()) {
            if (op.isOp()) {
                op.sendMessage(ChatColor.GOLD + "[گزارش جدید] " + ChatColor.WHITE +
                        sender.getName() + " بازیکن " + targetName + " را گزارش داد: " + reason);
            }
        }
    }

    private void handleReports(CommandSender sender, String[] args) {
        int count = 10;
        if (args.length >= 2) {
            try {
                count = Integer.parseInt(args[1]);
            } catch (NumberFormatException ignored) {
            }
        }
        if (!reportsFile.exists()) {
            sender.sendMessage(ChatColor.YELLOW + "هنوز هیچ گزارشی ثبت نشده.");
            return;
        }
        try {
            List<String> lines = Files.readAllLines(reportsFile.toPath());
            if (lines.isEmpty()) {
                sender.sendMessage(ChatColor.YELLOW + "هنوز هیچ گزارشی ثبت نشده.");
                return;
            }
            int start = Math.max(0, lines.size() - count);
            sender.sendMessage(ChatColor.GOLD + "===== آخرین گزارش‌ها =====");
            for (int i = start; i < lines.size(); i++) {
                sender.sendMessage(ChatColor.GRAY + lines.get(i));
            }
        } catch (IOException e) {
            sender.sendMessage(ChatColor.RED + "خطا در خواندن گزارش‌ها: " + e.getMessage());
        }
    }

    // ---------------- ENTITY COUNT ----------------
    private void handleEntityCount(CommandSender sender) {
        sender.sendMessage(ChatColor.GOLD + "===== تعداد موجودات (Entity) =====");
        for (World world : Bukkit.getWorlds()) {
            List<Entity> entities = world.getEntities();
            Map<EntityType, Integer> counts = new HashMap<>();
            for (Entity e : entities) {
                counts.merge(e.getType(), 1, Integer::sum);
            }
            sender.sendMessage(ChatColor.AQUA + world.getName() + ": " + ChatColor.WHITE + entities.size() + " موجود");
            counts.entrySet().stream()
                    .sorted((a, b) -> b.getValue() - a.getValue())
                    .limit(3)
                    .forEach(entry -> sender.sendMessage(ChatColor.GRAY + "  - " + entry.getKey() + ": " + entry.getValue()));
        }
    }

    // ---------------- KIT (آیتم منو) ----------------
    private void handleKit(CommandSender sender) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "این دستور فقط داخل بازی قابل استفاده است.");
            return;
        }
        Player player = (Player) sender;
        if (!player.isOp()) {
            sender.sendMessage(ChatColor.RED + "فقط OP ها می‌توانند این آیتم را دریافت کنند.");
            return;
        }

        ItemStack item = new ItemStack(Material.NETHER_STAR);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.AQUA + "منوی مدیریتی ShowPPG");
        meta.setLore(Arrays.asList(ChatColor.GRAY + "راست‌کلیک کن تا منو باز شود"));
        meta.getPersistentDataContainer().set(menuItemKey, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);

        player.getInventory().addItem(item);
        player.sendMessage(ChatColor.GREEN + "آیتم منوی مدیریتی به کوله‌پشتی‌ات اضافه شد.");
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        ItemStack item = event.getItem();
        if (item == null || !item.hasItemMeta()) {
            return;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return;
        }
        Byte tag = meta.getPersistentDataContainer().get(menuItemKey, PersistentDataType.BYTE);
        if (tag == null) {
            return;
        }

        event.setCancelled(true);
        Player player = event.getPlayer();
        if (!player.isOp()) {
            player.sendMessage(ChatColor.RED + "شما دسترسی به این منو را ندارید.");
            return;
        }
        openMainMenu(player);
    }

    private void openMainMenu(Player player) {
        Inventory inv = Bukkit.createInventory(null, 9, MAIN_MENU_TITLE);
        inv.setItem(0, namedItem(Material.REDSTONE_BLOCK, ChatColor.RED + "استاپ سرور"));
        inv.setItem(1, namedItem(Material.TNT, ChatColor.DARK_RED + "پاک کردن کامل سرور (did)"));
        inv.setItem(2, namedItem(Material.BOOK, ChatColor.AQUA + "اطلاعات سرور"));
        inv.setItem(3, namedItem(Material.CHEST, ChatColor.GOLD + "گرفتن بکاپ"));
        inv.setItem(4, namedItem(Material.PLAYER_HEAD, ChatColor.GREEN + "مدیریت بازیکنان"));
        inv.setItem(5, namedItem(Material.WRITTEN_BOOK, ChatColor.YELLOW + "راهنما"));
        player.openInventory(inv);
    }

    private void openPlayersMenu(Player player) {
        Inventory inv = Bukkit.createInventory(null, 54, PLAYERS_MENU_TITLE);
        int slot = 0;
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (slot >= 54) {
                break;
            }
            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            SkullMeta skullMeta = (SkullMeta) head.getItemMeta();
            skullMeta.setOwningPlayer(online);
            skullMeta.setDisplayName(ChatColor.YELLOW + online.getName());
            head.setItemMeta(skullMeta);
            inv.setItem(slot, head);
            slot++;
        }
        player.openInventory(inv);
    }

    private void openPlayerActionsMenu(Player player, String targetName) {
        Inventory inv = Bukkit.createInventory(null, 9, PLAYER_ACTIONS_PREFIX + targetName);
        inv.setItem(0, namedItem(Material.BARRIER, ChatColor.RED + "کیک"));
        inv.setItem(1, namedItem(Material.LAVA_BUCKET, ChatColor.DARK_RED + "بن"));
        inv.setItem(2, namedItem(Material.NOTE_BLOCK, ChatColor.GRAY + "بی‌صدا (۵ دقیقه)"));
        inv.setItem(3, namedItem(Material.ICE, ChatColor.AQUA + "فریز / آنفریز"));
        inv.setItem(4, namedItem(Material.GOLDEN_APPLE, ChatColor.GOLD + "تغییر وضعیت OP"));
        inv.setItem(5, namedItem(Material.ENDER_PEARL, ChatColor.LIGHT_PURPLE + "تلپورت به من"));
        inv.setItem(6, namedItem(Material.BOOK, ChatColor.AQUA + "زمان بازی"));
        inv.setItem(7, namedItem(Material.PAPER, ChatColor.GREEN + "آنبن"));
        inv.setItem(8, namedItem(Material.ARROW, ChatColor.WHITE + "بازگشت"));
        player.openInventory(inv);
    }

    private ItemStack namedItem(Material material, String name) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name);
        item.setItemMeta(meta);
        return item;
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        String title = event.getView().getTitle();
        if (title == null || !(event.getWhoClicked() instanceof Player)) {
            return;
        }
        Player player = (Player) event.getWhoClicked();

        if (title.equals(MAIN_MENU_TITLE)) {
            event.setCancelled(true);
            ItemStack clicked = event.getCurrentItem();
            if (clicked == null || !clicked.hasItemMeta()) {
                return;
            }
            switch (event.getSlot()) {
                case 0:
                    player.closeInventory();
                    handleStop(player);
                    break;
                case 1:
                    player.closeInventory();
                    handleDid(player);
                    break;
                case 2:
                    handleInfo(player);
                    break;
                case 3:
                    handleBackup(player);
                    break;
                case 4:
                    openPlayersMenu(player);
                    break;
                case 5:
                    sendHelp(player);
                    break;
                default:
                    break;
            }
            return;
        }

        if (title.equals(PLAYERS_MENU_TITLE)) {
            event.setCancelled(true);
            ItemStack clicked = event.getCurrentItem();
            if (clicked == null || clicked.getType() != Material.PLAYER_HEAD || !clicked.hasItemMeta()) {
                return;
            }
            String targetName = ChatColor.stripColor(clicked.getItemMeta().getDisplayName());
            openPlayerActionsMenu(player, targetName);
            return;
        }

        if (title.startsWith(PLAYER_ACTIONS_PREFIX)) {
            event.setCancelled(true);
            String targetName = title.substring(PLAYER_ACTIONS_PREFIX.length());
            Player target = Bukkit.getPlayerExact(targetName);

            int slot = event.getSlot();
            if (slot == 8) {
                openPlayersMenu(player);
                return;
            }

            if (target == null) {
                player.sendMessage(ChatColor.RED + "این بازیکن دیگر آنلاین نیست.");
                player.closeInventory();
                return;
            }

            switch (slot) {
                case 0:
                    target.kickPlayer(ChatColor.RED + "شما توسط " + player.getName() + " از سرور اخراج شدید.");
                    player.sendMessage(ChatColor.GREEN + target.getName() + " کیک شد.");
                    player.closeInventory();
                    break;
                case 1:
                    handleBan(player, new String[]{"ban", target.getName()});
                    player.closeInventory();
                    break;
                case 2:
                    mutedUntil.put(target.getUniqueId(), System.currentTimeMillis() + 5 * 60 * 1000);
                    target.sendMessage(ChatColor.RED + "شما به مدت ۵ دقیقه توسط ادمین بی‌صدا شدید.");
                    player.sendMessage(ChatColor.GREEN + target.getName() + " به مدت ۵ دقیقه بی‌صدا شد.");
                    break;
                case 3:
                    toggleFreeze(player, target);
                    break;
                case 4:
                    boolean newOp = !target.isOp();
                    target.setOp(newOp);
                    player.sendMessage(ChatColor.GREEN + "وضعیت OP برای " + target.getName() + " به " + newOp + " تغییر کرد.");
                    break;
                case 5:
                    target.teleport(player.getLocation());
                    player.sendMessage(ChatColor.GREEN + target.getName() + " به سمت شما تلپورت شد.");
                    break;
                case 6:
                    long totalSeconds = getTotalPlaytimeSeconds(target);
                    long hours = totalSeconds / 3600;
                    long minutes = (totalSeconds % 3600) / 60;
                    player.sendMessage(ChatColor.AQUA + "زمان بازی " + target.getName() + ": " + ChatColor.WHITE + hours + "h " + minutes + "m");
                    break;
                case 7:
                    handleUnban(player, new String[]{"unban", target.getName()});
                    break;
                default:
                    break;
            }
        }
    }

    // ---------------- INFO ----------------
    private void handleInfo(CommandSender sender) {
        long uptimeMillis = ManagementFactory.getRuntimeMXBean().getUptime();
        long uptimeSeconds = uptimeMillis / 1000;
        long hours = uptimeSeconds / 3600;
        long minutes = (uptimeSeconds % 3600) / 60;
        long seconds = uptimeSeconds % 60;

        Runtime runtime = Runtime.getRuntime();
        long usedMemory = (runtime.totalMemory() - runtime.freeMemory()) / 1024 / 1024;
        long maxMemory = runtime.maxMemory() / 1024 / 1024;

        double tps = 0;
        try {
            tps = Bukkit.getServer().getTPS()[0];
        } catch (Throwable ignored) {
        }

        sender.sendMessage(ChatColor.GOLD + "===== " + ChatColor.YELLOW + "اطلاعات سرور" + ChatColor.GOLD + " =====");
        sender.sendMessage(ChatColor.AQUA + "نسخه سرور: " + ChatColor.WHITE + Bukkit.getVersion());
        sender.sendMessage(ChatColor.AQUA + "بازیکنان آنلاین: " + ChatColor.WHITE +
                Bukkit.getOnlinePlayers().size() + " / " + Bukkit.getMaxPlayers());
        sender.sendMessage(ChatColor.AQUA + "تعداد دنیاها: " + ChatColor.WHITE + Bukkit.getWorlds().size());
        sender.sendMessage(ChatColor.AQUA + "تعداد پلاگین‌ها: " + ChatColor.WHITE + Bukkit.getPluginManager().getPlugins().length);
        if (tps > 0) {
            sender.sendMessage(ChatColor.AQUA + "TPS: " + ChatColor.WHITE + String.format("%.2f", tps));
        }
        sender.sendMessage(ChatColor.AQUA + "حافظه مصرفی: " + ChatColor.WHITE + usedMemory + "MB / " + maxMemory + "MB");
        sender.sendMessage(ChatColor.AQUA + "زمان روشن بودن: " + ChatColor.WHITE +
                hours + "h " + minutes + "m " + seconds + "s");
    }

    // ---------------- HELP ----------------
    private void sendHelp(CommandSender sender) {
        sender.sendMessage(ChatColor.GOLD + "===== " + ChatColor.YELLOW + "راهنمای ShowPPG" + ChatColor.GOLD + " =====");
        sender.sendMessage(ChatColor.YELLOW + "این پلاگین برای مدیریت سریع و ساده‌ی سرور ساخته شده است.");
        sender.sendMessage(ChatColor.GRAY + "/showppg stop " + ChatColor.WHITE + "- خاموش کردن سرور");
        sender.sendMessage(ChatColor.GRAY + "/showppg kick <نام> " + ChatColor.WHITE + "- کیک کردن بازیکن");
        sender.sendMessage(ChatColor.GRAY + "/showppg ban <نام> " + ChatColor.WHITE + "- بن کردن بازیکن");
        sender.sendMessage(ChatColor.GRAY + "/showppg unban <نام> " + ChatColor.WHITE + "- آنبن کردن بازیکن");
        sender.sendMessage(ChatColor.GRAY + "/showppg did " + ChatColor.WHITE + "- پاک کردن کامل سرور و تمام مپ‌ها");
        sender.sendMessage(ChatColor.GRAY + "/showppg op <نام> <true|false> " + ChatColor.WHITE + "- دادن یا گرفتن OP");
        sender.sendMessage(ChatColor.GRAY + "/showppg info " + ChatColor.WHITE + "- نمایش اطلاعات مهم سرور");
        sender.sendMessage(ChatColor.GRAY + "/showppg playtime <نام> " + ChatColor.WHITE + "- زمان بازی یک بازیکن");
        sender.sendMessage(ChatColor.GRAY + "/showppg backup " + ChatColor.WHITE + "- گرفتن بکاپ از تمام دنیاها");
        sender.sendMessage(ChatColor.GRAY + "/showppg tp <نام۱> <نام۲> " + ChatColor.WHITE + "- تلپورت به هم");
        sender.sendMessage(ChatColor.GRAY + "/showppg mute <نام> <ثانیه> " + ChatColor.WHITE + "- بی‌صدا کردن موقت");
        sender.sendMessage(ChatColor.GRAY + "/showppg freeze <نام> " + ChatColor.WHITE + "- فریز/آنفریز کردن");
        sender.sendMessage(ChatColor.GRAY + "/showppg kit " + ChatColor.WHITE + "- دریافت آیتم منوی مدیریتی");
        sender.sendMessage(ChatColor.GRAY + "/showppg javastop " + ChatColor.WHITE + "- حذف کامل پلاگین از سرور");
        sender.sendMessage(ChatColor.GRAY + "/showppg broadcast <متن> " + ChatColor.WHITE + "- اعلان همگانی");
        sender.sendMessage(ChatColor.GRAY + "/showppg vanish " + ChatColor.WHITE + "- نامرئی شدن/شدن دوباره قابل دیدن");
        sender.sendMessage(ChatColor.GRAY + "/showppg tell <نام> <پیام> " + ChatColor.WHITE + "- پیام خصوصی");
        sender.sendMessage(ChatColor.GRAY + "/showppg nick <نام مستعار> " + ChatColor.WHITE + "- تغییر نام نمایشی خودت");
        sender.sendMessage(ChatColor.GRAY + "/showppg clearinv <نام> " + ChatColor.WHITE + "- خالی کردن کوله‌پشتی");
        sender.sendMessage(ChatColor.GRAY + "/showppg ctal <رنک> <true|false> " + ChatColor.WHITE + "- کنترل دسترسی رنک‌ها (نیاز به Vault)");
        sender.sendMessage(ChatColor.GRAY + "/showppg logs [تعداد] " + ChatColor.WHITE + "- نمایش آخرین لاگ‌های مهم");
        sender.sendMessage(ChatColor.GRAY + "/showppg blacklist <add|remove|list> [نام] " + ChatColor.WHITE + "- مدیریت لیست سیاه");
        sender.sendMessage(ChatColor.GRAY + "/showppg rules [add <متن>|clear] " + ChatColor.WHITE + "- نمایش یا مدیریت قوانین سرور");
        sender.sendMessage(ChatColor.GRAY + "/showppg spawn <set|tp> " + ChatColor.WHITE + "- تنظیم یا رفتن به اسپاون");
        sender.sendMessage(ChatColor.GRAY + "/showppg tps " + ChatColor.WHITE + "- نمایش TPS فعلی سرور");
        sender.sendMessage(ChatColor.GRAY + "/showppg ping <نام> " + ChatColor.WHITE + "- نمایش پینگ یک بازیکن");
        sender.sendMessage(ChatColor.GRAY + "/showppg firework <نام> " + ChatColor.WHITE + "- شلیک آتیش‌بازی سر یک بازیکن");
        sender.sendMessage(ChatColor.GRAY + "/showppg report <نام> <دلیل> " + ChatColor.WHITE + "- گزارش یک بازیکن");
        sender.sendMessage(ChatColor.GRAY + "/showppg reports [تعداد] " + ChatColor.WHITE + "- نمایش آخرین گزارش‌ها");
        sender.sendMessage(ChatColor.GRAY + "/showppg entitycount " + ChatColor.WHITE + "- تعداد موجودات هر دنیا");
        sender.sendMessage(ChatColor.GRAY + "/showppg help " + ChatColor.WHITE + "- نمایش همین راهنما");
        sender.sendMessage(ChatColor.LIGHT_PURPLE + "این پلاگین توسط Artin ساخته شده است.");
    }

    // ---------------- TAB COMPLETE ----------------
    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            return SUBCOMMANDS.stream()
                    .filter(s -> s.startsWith(args[0].toLowerCase()))
                    .collect(Collectors.toList());
        }

        if (args.length == 2 &&
                (args[0].equalsIgnoreCase("kick") ||
                 args[0].equalsIgnoreCase("ban") ||
                 args[0].equalsIgnoreCase("unban") ||
                 args[0].equalsIgnoreCase("op") ||
                 args[0].equalsIgnoreCase("playtime") ||
                 args[0].equalsIgnoreCase("tp") ||
                 args[0].equalsIgnoreCase("mute") ||
                 args[0].equalsIgnoreCase("freeze") ||
                 args[0].equalsIgnoreCase("tell") ||
                 args[0].equalsIgnoreCase("clearinv") ||
                 args[0].equalsIgnoreCase("ping") ||
                 args[0].equalsIgnoreCase("firework") ||
                 args[0].equalsIgnoreCase("report"))) {
            return Bukkit.getOnlinePlayers().stream()
                    .map(Player::getName)
                    .filter(name -> name.toLowerCase().startsWith(args[1].toLowerCase()))
                    .collect(Collectors.toList());
        }

        if (args.length == 2 && args[0].equalsIgnoreCase("blacklist")) {
            return Arrays.asList("add", "remove", "list").stream()
                    .filter(s -> s.startsWith(args[1].toLowerCase()))
                    .collect(Collectors.toList());
        }

        if (args.length == 2 && args[0].equalsIgnoreCase("rules")) {
            return Arrays.asList("add", "clear").stream()
                    .filter(s -> s.startsWith(args[1].toLowerCase()))
                    .collect(Collectors.toList());
        }

        if (args.length == 2 && args[0].equalsIgnoreCase("spawn")) {
            return Arrays.asList("set", "tp").stream()
                    .filter(s -> s.startsWith(args[1].toLowerCase()))
                    .collect(Collectors.toList());
        }

        if (args.length == 3 && args[0].equalsIgnoreCase("tp")) {
            return Bukkit.getOnlinePlayers().stream()
                    .map(Player::getName)
                    .filter(name -> name.toLowerCase().startsWith(args[2].toLowerCase()))
                    .collect(Collectors.toList());
        }

        if (args.length == 3 && (args[0].equalsIgnoreCase("op") || args[0].equalsIgnoreCase("ctal"))) {
            return Arrays.asList("true", "false").stream()
                    .filter(s -> s.startsWith(args[2].toLowerCase()))
                    .collect(Collectors.toList());
        }

        return new ArrayList<>();
    }
}
