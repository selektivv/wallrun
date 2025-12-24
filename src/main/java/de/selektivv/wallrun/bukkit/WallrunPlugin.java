package de.selektivv.wallrun.bukkit;

import com.google.gson.Gson;
import com.google.gson.JsonSyntaxException;
import de.selektivv.wallrun.core.Vec3;
import de.selektivv.wallrun.core.WallrunConfig;
import de.selektivv.wallrun.core.WallrunEngine;
import de.selektivv.wallrun.core.WallrunInput;
import de.selektivv.wallrun.core.WallrunOutput;
import de.selektivv.wallrun.core.WallrunState;
import de.selektivv.wallrun.core.WallrunWorld;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.OldEnum;
import org.bukkit.util.Vector;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.logging.Level;

public final class WallrunPlugin extends JavaPlugin implements Listener, TabCompleter {

    private static final Gson GSON = new Gson();
    private static final String[] MODRINTH_LOADERS = new String[] { "bukkit", "spigot", "paper", "purpur" };
    private static final int GUI_PAGE_SIZE = 45;
    private static final int GUI_CONFIG_SIZE = 54;
    private static final int SETUP_SIZE = 54;

    private final Set<UUID> disabledPlayers = ConcurrentHashMap.newKeySet();
    private final Map<UUID, WallrunState> states = new ConcurrentHashMap<>();
    private final Map<UUID, Boolean> lastOnGround = new ConcurrentHashMap<>();
    private final Map<UUID, Boolean> lastJumpInput = new ConcurrentHashMap<>();
    private final Map<UUID, Boolean> forwardInput = new ConcurrentHashMap<>();
    private final Map<UUID, BossBar> staminaBars = new ConcurrentHashMap<>();
    private final Set<UUID> staminaDisplayDisabled = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Map<String, Object>> playerOverrides = new ConcurrentHashMap<>();
    private final Map<UUID, WallrunEngine> playerEngines = new ConcurrentHashMap<>();
    private final Map<UUID, WallrunConfig> playerConfigs = new ConcurrentHashMap<>();
    private final Map<UUID, PendingInput> pendingInputs = new ConcurrentHashMap<>();
    private final Map<UUID, SetupSession> setupSessions = new ConcurrentHashMap<>();

    private WallrunConfig config;
    private WallrunEngine engine;
    private File playerOverridesFile;
    private Sound wallrunStartSound;
    private float wallrunStartVolume;
    private float wallrunStartPitch;
    private Sound wallrunJumpSoundMain;
    private float wallrunJumpVolumeMain;
    private float wallrunJumpPitchMain;
    private Sound wallrunJumpSoundAccent;
    private float wallrunJumpVolumeAccent;
    private float wallrunJumpPitchAccent;
    private boolean wallrunSoundsEnabled;
    private int jumpParticleCount;
    private Particle jumpParticleType;
    private double jumpParticleOffsetX;
    private double jumpParticleOffsetY;
    private double jumpParticleOffsetZ;
    private double jumpParticleSpeed;
    private StaminaDisplay staminaDisplay;
    private String staminaTitleFormat;
    private String staminaBossbarFormat;
    private int staminaTitleFadeIn;
    private int staminaTitleStay;
    private int staminaTitleFadeOut;
    private int staminaBarLength;
    private String staminaBarFilled;
    private String staminaBarEmpty;
    private String staminaBarOpen;
    private String staminaBarClose;
    private boolean staminaBarBold;
    private ChatColor staminaBarFilledColor;
    private ChatColor staminaBarEmptyColor;
    private ChatColor staminaBarFrameColor;
    private ChatColor staminaPercentColor;
    private BarColor staminaBossbarColorFull;
    private BarColor staminaBossbarColorMid;
    private BarColor staminaBossbarColorLow;
    private BarStyle staminaBossbarStyle;
    private boolean updateCheckEnabled;
    private boolean updateCheckNotifyOps;
    private boolean updateCheckNotifyStartup;
    private String updateCheckChannel;
    private String updateCheckProjectId;
    private long updateCheckIntervalMs;
    private int updateCheckTimeoutMs;
    private final AtomicBoolean updateCheckRunning = new AtomicBoolean(false);
    private volatile UpdateResult updateResult;

    @Override
    public void onEnable() {
        logBootLogo();
        PluginCommand wallrunCommand = getCommand("wallrun");
        if (wallrunCommand != null) {
            wallrunCommand.setExecutor(this);
            wallrunCommand.setTabCompleter(this);
        } else {
            getLogger().warning("Command 'wallrun' not found in plugin.yml");
        }
        ensureConfigDefaults();
        loadConfig();
        loadPlayerOverrides();
        refreshEngines();
        getServer().getPluginManager().registerEvents(this, this);
        registerInputListener();
        scheduleUpdateCheck(true, result -> {
            if (!updateCheckNotifyStartup) {
                return;
            }
            if (result.error != null) {
                getLogger().log(Level.WARNING, "Update check failed: {0}", result.error);
                return;
            }
            if (result.updateAvailable) {
                String url = result.latestUrl == null ? "modrinth.com" : result.latestUrl;
                getLogger().log(Level.INFO,
                        "Update available: {0} -> {1} ({2})",
                        new Object[] { result.currentVersion, result.latestVersion, url });
            }
        });
    }

    @Override
    public void onDisable() {
        disabledPlayers.clear();
        states.clear();
        lastOnGround.clear();
        lastJumpInput.clear();
        forwardInput.clear();
        staminaDisplayDisabled.clear();
        staminaBars.values().forEach(BossBar::removeAll);
        staminaBars.clear();
        playerEngines.clear();
        playerConfigs.clear();
        setupSessions.clear();
        savePlayerOverrides();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (sender == null) {
            return true;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Only players can use this command.");
            return true;
        }
        if (!player.hasPermission("wallrun.command")) {
            player.sendMessage("You do not have permission to use Wallrun.");
            return true;
        }
        if (args.length < 1) {
            sendHelp(player);
            return true;
        }
        String arg = args[0].toLowerCase(Locale.ROOT);
        switch (arg) {
            case "enable", "on" -> {
                if (!player.hasPermission("wallrun.toggle.on")) {
                    player.sendMessage("You do not have permission to use Wallrun.");
                    return true;
                }
                disabledPlayers.remove(player.getUniqueId());
                player.sendMessage("Wallrun enabled.");
                return true;
            }
            case "disable", "off" -> {
                if (!player.hasPermission("wallrun.toggle.off")) {
                    player.sendMessage("You do not have permission to use Wallrun.");
                    return true;
                }
                disabledPlayers.add(player.getUniqueId());
                player.sendMessage("Wallrun disabled.");
                return true;
            }
            case "status" -> {
                sendStatus(player);
                return true;
            }
            case "reload" -> {
                if (!player.hasPermission("wallrun.reload")) {
                    player.sendMessage("You do not have permission for this command.");
                    return true;
                }
                reloadConfig();
                loadConfig();
                refreshEngines();
                scheduleUpdateCheck(true, null);
                player.sendMessage("Wallrun configuration reloaded.");
                return true;
            }
            case "config" -> {
                if (args.length < 3) {
                    sendConfigHelp(player);
                    return true;
                }
                String scope = args[1].toLowerCase(Locale.ROOT);
                String action = args[2].toLowerCase(Locale.ROOT);
                return switch (scope) {
                    case "global" -> handleGlobalConfig(player, action, args);
                    case "self" -> handleSelfConfig(player, action, args);
                    case "player" -> handlePlayerConfig(player, action, args);
                    default -> {
                        sendConfigHelp(player);
                        yield true;
                    }
                };
            }
            case "stamina" -> {
                if (args.length < 2) {
                    sendStaminaHelp(player);
                    return true;
                }
                String action = args[1].toLowerCase(Locale.ROOT);
                switch (action) {
                    case "on", "enable", "show" -> {
                        staminaDisplayDisabled.remove(player.getUniqueId());
                        WallrunState state = states.get(player.getUniqueId());
                        if (state != null) {
                            updateStaminaDisplay(player, state);
                        }
                        player.sendMessage("Stamina display enabled.");
                        return true;
                    }
                    case "off", "disable", "hide" -> {
                        staminaDisplayDisabled.add(player.getUniqueId());
                        hideStaminaDisplay(player);
                        player.sendMessage("Stamina display disabled.");
                        return true;
                    }
                    case "status" -> {
                        boolean disabled = staminaDisplayDisabled.contains(player.getUniqueId());
                        player.sendMessage("Stamina display: " + (disabled ? "disabled" : "enabled") + ".");
                        return true;
                    }
                    default -> {
                        sendStaminaHelp(player);
                        return true;
                    }
                }
            }
            case "gui" -> {
                if (args.length >= 2 && "admin".equalsIgnoreCase(args[1])) {
                    if (!hasAdminMenuPermission(player)) {
                        player.sendMessage("You do not have permission for this menu.");
                        return true;
                    }
                    openAdminMenu(player);
                    return true;
                }
                openMainMenu(player);
                return true;
            }
            case "setup" -> {
                if (!canUseSetup(player)) {
                    player.sendMessage("You do not have permission for this command.");
                    return true;
                }
                openSetupMenu(player, SetupPage.INTRO);
                return true;
            }
            default -> {
                sendHelp(player);
                return true;
            }
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (command == null) {
            return Collections.emptyList();
        }
        if (!"wallrun".equalsIgnoreCase(command.getName())) {
            return Collections.emptyList();
        }
        if (args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            List<String> options = List.of("status", "enable", "disable", "config", "stamina", "reload", "gui", "setup");
            if (prefix.isEmpty()) {
                return options;
            }
            return options.stream()
                    .filter(option -> option.startsWith(prefix))
                    .toList();
        }
        if (args.length == 2 && "gui".equalsIgnoreCase(args[0])) {
            String prefix = args[1].toLowerCase(Locale.ROOT);
            List<String> options = List.of("admin");
            if (prefix.isEmpty()) {
                return options;
            }
            return options.stream()
                    .filter(option -> option.startsWith(prefix))
                    .toList();
        }
        if (args.length == 2 && "stamina".equalsIgnoreCase(args[0])) {
            String prefix = args[1].toLowerCase(Locale.ROOT);
            List<String> options = List.of("on", "off", "status");
            if (prefix.isEmpty()) {
                return options;
            }
            return options.stream()
                    .filter(option -> option.startsWith(prefix))
                    .toList();
        }
        if (args.length == 2 && "config".equalsIgnoreCase(args[0])) {
            String prefix = args[1].toLowerCase(Locale.ROOT);
            List<String> options = List.of("global", "self", "player");
            if (prefix.isEmpty()) {
                return options;
            }
            return options.stream()
                    .filter(option -> option.startsWith(prefix))
                    .toList();
        }
        if (args.length == 3 && "config".equalsIgnoreCase(args[0])) {
            String scope = args[1].toLowerCase(Locale.ROOT);
            String prefix = args[2].toLowerCase(Locale.ROOT);
            List<String> options = switch (scope) {
                case "global" -> List.of("get", "set");
                case "self" -> List.of("get", "set", "reset");
                case "player" -> List.of("get", "set", "reset");
                default -> Collections.emptyList();
            };
            if (prefix.isEmpty()) {
                return options;
            }
            return options.stream()
                    .filter(option -> option.startsWith(prefix))
                    .toList();
        }
        if (args.length == 4 && "config".equalsIgnoreCase(args[0])) {
            String scope = args[1].toLowerCase(Locale.ROOT);
            String action = args[2].toLowerCase(Locale.ROOT);
            String prefix = args[3].toLowerCase(Locale.ROOT);
            if ("player".equals(scope)) {
                return getServer().getOnlinePlayers().stream()
                        .map(Player::getName)
                        .filter(name -> name.toLowerCase(Locale.ROOT).startsWith(prefix))
                        .toList();
            }
            if (action.equals("get") || action.equals("set") || action.equals("reset")) {
                return ConfigEntry.keys().stream()
                        .filter(option -> option.startsWith(prefix))
                        .toList();
            }
        }
        if (args.length == 5 && "config".equalsIgnoreCase(args[0])) {
            String scope = args[1].toLowerCase(Locale.ROOT);
            String action = args[2].toLowerCase(Locale.ROOT);
            if ("player".equals(scope)) {
                String prefix = args[4].toLowerCase(Locale.ROOT);
                return ConfigEntry.keys().stream()
                        .filter(option -> option.startsWith(prefix))
                        .toList();
            }
            if ("set".equals(action)) {
                ConfigEntry entry = ConfigEntry.byKey(args[3].toLowerCase(Locale.ROOT));
                if (entry == null) {
                    return Collections.emptyList();
                }
                String prefix = args[4].toLowerCase(Locale.ROOT);
                List<String> options = entry.suggestValues();
                if (options.isEmpty()) {
                    return options;
                }
                return options.stream()
                        .filter(option -> option.toLowerCase(Locale.ROOT).startsWith(prefix))
                        .toList();
            }
        }
        if (args.length >= 6 && "config".equalsIgnoreCase(args[0])) {
            String scope = args[1].toLowerCase(Locale.ROOT);
            String action = args[2].toLowerCase(Locale.ROOT);
            if ("player".equals(scope) && "set".equals(action)) {
                ConfigEntry entry = ConfigEntry.byKey(args[4].toLowerCase(Locale.ROOT));
                if (entry == null) {
                    return Collections.emptyList();
                }
                String prefix = args[5].toLowerCase(Locale.ROOT);
                List<String> options = entry.suggestValues();
                if (options.isEmpty()) {
                    return options;
                }
                return options.stream()
                        .filter(option -> option.toLowerCase(Locale.ROOT).startsWith(prefix))
                        .toList();
            }
        }
        return Collections.emptyList();
    }

    private void sendHelp(Player player) {
        player.sendMessage("Wallrun commands:");
        player.sendMessage("/wallrun status");
        player.sendMessage("/wallrun enable");
        player.sendMessage("/wallrun disable");
        player.sendMessage("/wallrun config global get <path>");
        player.sendMessage("/wallrun config global set <path> <value>");
        player.sendMessage("/wallrun config self get <path>");
        player.sendMessage("/wallrun config self set <path> <value>");
        player.sendMessage("/wallrun config self reset [<path>]");
        player.sendMessage("/wallrun config player get <player> <path>");
        player.sendMessage("/wallrun config player set <player> <path> <value>");
        player.sendMessage("/wallrun config player reset <player> [<path>]");
        player.sendMessage("/wallrun stamina on|off");
        player.sendMessage("/wallrun reload");
        player.sendMessage("/wallrun gui [admin]");
        player.sendMessage("/wallrun setup");
    }

    private void sendConfigHelp(Player player) {
        player.sendMessage("Usage: /wallrun config <global|self|player> <get|set|reset> ...");
        player.sendMessage("Global: /wallrun config global get <path>");
        player.sendMessage("        /wallrun config global set <path> <value>");
        player.sendMessage("Self:   /wallrun config self get <path>");
        player.sendMessage("        /wallrun config self set <path> <value>");
        player.sendMessage("        /wallrun config self reset [<path>]");
        player.sendMessage("Player: /wallrun config player get <player> <path>");
        player.sendMessage("        /wallrun config player set <player> <path> <value>");
        player.sendMessage("        /wallrun config player reset <player> [<path>]");
    }

    private void sendStaminaHelp(Player player) {
        player.sendMessage("Usage: /wallrun stamina <on|off|status>");
    }

    private void sendStatus(Player player) {
        UUID id = player.getUniqueId();
        WallrunState state = states.get(id);
        boolean active = state != null && state.activeWallrun;
        boolean enabled = !disabledPlayers.contains(id);
        player.sendMessage("Wallrun status: " + (active ? "active" : "inactive")
                + " (toggle: " + (enabled ? "enabled" : "disabled") + ")");
        boolean staminaEnabled = isStaminaEnabledFor(player);
        boolean displayDisabled = staminaDisplayDisabled.contains(id);
        StaminaDisplay displayMode = staminaDisplay;
        Object displayOverride = getOverrideValue(id, "wallrun.stamina_display");
        if (displayOverride != null) {
            displayMode = StaminaDisplay.from(String.valueOf(displayOverride));
        }
        String displayName = displayMode.name().toLowerCase(Locale.ROOT);
        player.sendMessage("Stamina: " + (staminaEnabled ? "enabled" : "disabled")
                + ", display: " + (displayDisabled ? "disabled" : displayName));
        WallrunConfig effective = getEffectiveConfig(id);
        player.sendMessage("Speed: " + effective.wallrunSpeed
                + ", push: " + effective.wallrunPush
                + ", max duration: " + effective.wallrunMaxDurationMs + "ms");
    }

    private boolean handleGlobalConfig(Player player, String action, String[] args) {
        if ("get".equals(action)) {
            if (args.length != 4) {
                player.sendMessage("Usage: /wallrun config global get <path>");
                return true;
            }
            String key = args[3].toLowerCase(Locale.ROOT);
            ConfigEntry entry = ConfigEntry.byKey(key);
            if (entry == null) {
                player.sendMessage("Unknown config path: " + key);
                return true;
            }
            if (!hasConfigPermission(player, entry.key)) {
                player.sendMessage("You do not have permission for this setting.");
                return true;
            }
            Object value = getConfig().get(entry.key);
            player.sendMessage("Global config: " + entry.key + " = " + String.valueOf(value));
            return true;
        }
        if ("set".equals(action)) {
            if (args.length < 5) {
                player.sendMessage("Usage: /wallrun config global set <path> <value>");
                return true;
            }
            String key = args[3].toLowerCase(Locale.ROOT);
            ConfigEntry entry = ConfigEntry.byKey(key);
            if (entry == null) {
                player.sendMessage("Unknown config path: " + key);
                return true;
            }
            if (!hasConfigPermission(player, entry.key)) {
                player.sendMessage("You do not have permission for this setting.");
                return true;
            }
            String valueRaw = joinArgs(args, 4);
            Object parsed = entry.parseValue(valueRaw);
            if (parsed == null) {
                player.sendMessage("Invalid value for " + entry.key + ".");
                return true;
            }
            getConfig().set(entry.key, parsed);
            saveConfig();
            loadConfig();
            refreshEngines();
            player.sendMessage("Global config set: " + entry.key + " = " + parsed);
            return true;
        }
        player.sendMessage("Usage: /wallrun config global <get|set> ...");
        return true;
    }

    private boolean handleSelfConfig(Player player, String action, String[] args) {
        if ("get".equals(action)) {
            if (args.length != 4) {
                player.sendMessage("Usage: /wallrun config self get <path>");
                return true;
            }
            String key = args[3].toLowerCase(Locale.ROOT);
            ConfigEntry entry = ConfigEntry.byKey(key);
            if (entry == null) {
                player.sendMessage("Unknown config path: " + key);
                return true;
            }
            if (!hasConfigPermission(player, entry.key)) {
                player.sendMessage("You do not have permission for this setting.");
                return true;
            }
            Object effective = getEffectiveValue(player.getUniqueId(), entry);
            Object globalValue = getGlobalValue(entry);
            String suffix = Objects.equals(effective, globalValue) ? "" : " (global: " + globalValue + ")";
            player.sendMessage("Your config: " + entry.key + " = " + effective + suffix);
            return true;
        }
        if ("set".equals(action)) {
            if (args.length < 5) {
                player.sendMessage("Usage: /wallrun config self set <path> <value>");
                return true;
            }
            String key = args[3].toLowerCase(Locale.ROOT);
            ConfigEntry entry = ConfigEntry.byKey(key);
            if (entry == null) {
                player.sendMessage("Unknown config path: " + key);
                return true;
            }
            if (!hasConfigPermission(player, entry.key)) {
                player.sendMessage("You do not have permission for this setting.");
                return true;
            }
            String valueRaw = joinArgs(args, 4);
            Object parsed = entry.parseValue(valueRaw);
            if (parsed == null) {
                player.sendMessage("Invalid value for " + entry.key + ".");
                return true;
            }
            setPlayerOverride(player.getUniqueId(), entry, parsed);
            applyOverridesToPlayer(player);
            player.sendMessage("Your config set: " + entry.key + " = " + parsed);
            return true;
        }
        if ("reset".equals(action)) {
            if (args.length == 3) {
                if (!player.hasPermission("wallrun.config.*")) {
                    player.sendMessage("You do not have permission for this setting.");
                    return true;
                }
                clearPlayerOverrides(player.getUniqueId());
                applyOverridesToPlayer(player);
                player.sendMessage("Your config overrides reset.");
                return true;
            }
            if (args.length == 4) {
                String key = args[3].toLowerCase(Locale.ROOT);
                ConfigEntry entry = ConfigEntry.byKey(key);
                if (entry == null) {
                    player.sendMessage("Unknown config path: " + key);
                    return true;
                }
                if (!hasConfigPermission(player, entry.key)) {
                    player.sendMessage("You do not have permission for this setting.");
                    return true;
                }
                clearPlayerOverride(player.getUniqueId(), entry.key);
                applyOverridesToPlayer(player);
                player.sendMessage("Your config reset: " + entry.key);
                return true;
            }
            player.sendMessage("Usage: /wallrun config self reset [<path>]");
            return true;
        }
        player.sendMessage("Usage: /wallrun config self <get|set|reset> ...");
        return true;
    }

    private boolean handlePlayerConfig(Player player, String action, String[] args) {
        if (!player.hasPermission("wallrun.config.player")) {
            player.sendMessage("You do not have permission for this setting.");
            return true;
        }
        if ("get".equals(action)) {
            if (args.length != 5) {
                player.sendMessage("Usage: /wallrun config player get <player> <path>");
                return true;
            }
            Player target = getServer().getPlayerExact(args[3]);
            UUID targetId = target != null ? target.getUniqueId() : resolveOfflineUuid(args[3]);
            if (targetId == null) {
                player.sendMessage("Unknown player: " + args[3]);
                return true;
            }
            String key = args[4].toLowerCase(Locale.ROOT);
            ConfigEntry entry = ConfigEntry.byKey(key);
            if (entry == null) {
                player.sendMessage("Unknown config path: " + key);
                return true;
            }
            if (!hasConfigPermission(player, entry.key)) {
                player.sendMessage("You do not have permission for this setting.");
                return true;
            }
            Object effective = getEffectiveValue(targetId, entry);
            Object globalValue = getGlobalValue(entry);
            String suffix = Objects.equals(effective, globalValue) ? "" : " (global: " + globalValue + ")";
            player.sendMessage("Player config: " + entry.key + " = " + effective + suffix);
            return true;
        }
        if ("set".equals(action)) {
            if (args.length < 6) {
                player.sendMessage("Usage: /wallrun config player set <player> <path> <value>");
                return true;
            }
            Player target = getServer().getPlayerExact(args[3]);
            UUID targetId = target != null ? target.getUniqueId() : resolveOfflineUuid(args[3]);
            if (targetId == null) {
                player.sendMessage("Unknown player: " + args[3]);
                return true;
            }
            String key = args[4].toLowerCase(Locale.ROOT);
            ConfigEntry entry = ConfigEntry.byKey(key);
            if (entry == null) {
                player.sendMessage("Unknown config path: " + key);
                return true;
            }
            if (!hasConfigPermission(player, entry.key)) {
                player.sendMessage("You do not have permission for this setting.");
                return true;
            }
            String valueRaw = joinArgs(args, 5);
            Object parsed = entry.parseValue(valueRaw);
            if (parsed == null) {
                player.sendMessage("Invalid value for " + entry.key + ".");
                return true;
            }
            setPlayerOverride(targetId, entry, parsed);
            if (target != null) {
                applyOverridesToPlayer(target);
            }
            player.sendMessage("Player config set: " + entry.key + " = " + parsed);
            return true;
        }
        if ("reset".equals(action)) {
            if (args.length == 4) {
                if (!player.hasPermission("wallrun.config.*")) {
                    player.sendMessage("You do not have permission for this setting.");
                    return true;
                }
                UUID targetId = resolveOfflineUuid(args[3]);
                if (targetId == null) {
                    player.sendMessage("Unknown player: " + args[3]);
                    return true;
                }
                clearPlayerOverrides(targetId);
                Player target = getServer().getPlayerExact(args[3]);
                if (target != null) {
                    applyOverridesToPlayer(target);
                }
                player.sendMessage("Player config overrides reset.");
                return true;
            }
            if (args.length == 5) {
                UUID targetId = resolveOfflineUuid(args[3]);
                if (targetId == null) {
                    player.sendMessage("Unknown player: " + args[3]);
                    return true;
                }
                String key = args[4].toLowerCase(Locale.ROOT);
                ConfigEntry entry = ConfigEntry.byKey(key);
                if (entry == null) {
                    player.sendMessage("Unknown config path: " + key);
                    return true;
                }
                if (!hasConfigPermission(player, entry.key)) {
                    player.sendMessage("You do not have permission for this setting.");
                    return true;
                }
                clearPlayerOverride(targetId, entry.key);
                Player target = getServer().getPlayerExact(args[3]);
                if (target != null) {
                    applyOverridesToPlayer(target);
                }
                player.sendMessage("Player config reset: " + entry.key);
                return true;
            }
            player.sendMessage("Usage: /wallrun config player reset <player> [<path>]");
            return true;
        }
        player.sendMessage("Usage: /wallrun config player <get|set|reset> ...");
        return true;
    }

    private boolean hasConfigPermission(Player player, String key) {
        return player.hasPermission("wallrun.config." + key) || player.hasPermission("wallrun.config.*");
    }

    private boolean canUseSetup(Player player) {
        return player.isOp() || player.hasPermission("wallrun.admin") || player.hasPermission("wallrun.reload");
    }

    private boolean hasAdminMenuPermission(Player player) {
        if (player.hasPermission("wallrun.config.*")
                || player.hasPermission("wallrun.config.player")
                || player.hasPermission("wallrun.reload")) {
            return true;
        }
        for (ConfigEntry entry : ConfigEntry.values()) {
            if (player.hasPermission("wallrun.config." + entry.key)) {
                return true;
            }
        }
        return false;
    }

    @EventHandler
    public void onGuiClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        Inventory inventory = event.getInventory();
        if (!(inventory.getHolder() instanceof GuiHolder holder)) {
            if (inventory.getHolder() instanceof SetupHolder setupHolder) {
                int rawSlot = event.getRawSlot();
                if (rawSlot < 0 || rawSlot >= inventory.getSize()) {
                    return;
                }
                event.setCancelled(true);
                handleSetupClick(player, setupHolder.page, rawSlot, event.getClick());
            }
            return;
        }
        int rawSlot = event.getRawSlot();
        if (rawSlot < 0 || rawSlot >= inventory.getSize()) {
            return;
        }
        event.setCancelled(true);
        switch (holder.type) {
            case MAIN -> handleMainMenuClick(player, rawSlot);
            case ADMIN_MAIN -> handleAdminMenuClick(player, rawSlot);
            case PLAYER_SELECT -> handlePlayerSelectClick(player, rawSlot, holder.page);
            case CONFIG -> handleConfigMenuClick(player, rawSlot, event.getClick(), holder);
            default -> {
            }
        }
    }

    @EventHandler
    public void onGuiChatInput(AsyncPlayerChatEvent event) {
        Player player = event.getPlayer();
        PendingInput pending = pendingInputs.get(player.getUniqueId());
        if (pending == null) {
            return;
        }
        event.setCancelled(true);
        String message = event.getMessage();
        getServer().getScheduler().runTask(this, () -> handlePendingInput(player, pending, message));
    }

    private UUID resolveOfflineUuid(String name) {
        Player online = getServer().getPlayerExact(name);
        if (online != null) {
            return online.getUniqueId();
        }
        org.bukkit.OfflinePlayer offline = getServer().getOfflinePlayer(name);
        if (!offline.hasPlayedBefore() && !offline.isOnline()) {
            return null;
        }
        return offline.getUniqueId();
    }

    private WallrunEngine selectEngine(Player player) {
        UUID id = player.getUniqueId();
        if (!playerOverrides.containsKey(id)) {
            return engine;
        }
        WallrunEngine cached = playerEngines.get(id);
        if (cached != null) {
            return cached;
        }
        refreshPlayerEngine(id);
        return playerEngines.getOrDefault(id, engine);
    }

    private void refreshEngines() {
        engine = new WallrunEngine(config);
        playerEngines.clear();
        playerConfigs.clear();
        for (UUID id : playerOverrides.keySet()) {
            WallrunConfig effective = buildEffectiveConfig(id);
            playerConfigs.put(id, effective);
            playerEngines.put(id, new WallrunEngine(effective));
        }
    }

    private void refreshPlayerEngine(UUID id) {
        if (!playerOverrides.containsKey(id)) {
            playerEngines.remove(id);
            playerConfigs.remove(id);
            return;
        }
        WallrunConfig effective = buildEffectiveConfig(id);
        playerConfigs.put(id, effective);
        playerEngines.put(id, new WallrunEngine(effective));
    }

    private void applyOverridesToPlayer(Player player) {
        UUID id = player.getUniqueId();
        refreshPlayerEngine(id);
        WallrunState state = states.get(id);
        if (state != null) {
            updateStaminaDisplay(player, state);
        } else {
            hideStaminaDisplay(player);
        }
    }

    private Object getGlobalValue(ConfigEntry entry) {
        Object value = getConfig().get(entry.key);
        return normalizeOverrideValue(entry, value);
    }

    private Object getEffectiveValue(UUID id, ConfigEntry entry) {
        Object override = getOverrideValue(id, entry.key);
        if (override != null) {
            return override;
        }
        return getGlobalValue(entry);
    }

    private Object getOverrideValue(UUID id, String key) {
        Map<String, Object> overrides = playerOverrides.get(id);
        if (overrides == null) {
            return null;
        }
        return overrides.get(key);
    }

    private void setPlayerOverride(UUID id, ConfigEntry entry, Object value) {
        Object globalValue = getGlobalValue(entry);
        if (Objects.equals(value, globalValue)) {
            clearPlayerOverride(id, entry.key);
            if ("wallrun.stamina_enabled".equals(entry.key)) {
                resetStaminaState(id);
            }
            return;
        }
        Map<String, Object> overrides = playerOverrides.computeIfAbsent(id, ignored -> new ConcurrentHashMap<>());
        overrides.put(entry.key, value);
        refreshPlayerEngine(id);
        if ("wallrun.stamina_enabled".equals(entry.key)) {
            resetStaminaState(id);
        }
        savePlayerOverrides();
    }

    private void clearPlayerOverride(UUID id, String key) {
        Map<String, Object> overrides = playerOverrides.get(id);
        if (overrides == null) {
            return;
        }
        overrides.remove(key);
        if (overrides.isEmpty()) {
            playerOverrides.remove(id);
        }
        refreshPlayerEngine(id);
        if ("wallrun.stamina_enabled".equals(key)) {
            resetStaminaState(id);
        }
        savePlayerOverrides();
    }

    private void clearPlayerOverrides(UUID id) {
        playerOverrides.remove(id);
        refreshPlayerEngine(id);
        resetStaminaState(id);
        savePlayerOverrides();
    }

    private void resetStaminaState(UUID id) {
        WallrunState state = states.get(id);
        if (state != null) {
            state.staminaExhausted = false;
            state.staminaRemaining = 1.0D;
        }
    }

    private boolean isStaminaEnabledFor(Player player) {
        Object override = getOverrideValue(player.getUniqueId(), "wallrun.stamina_enabled");
        if (override != null) {
            return toBoolean(override, config.staminaEnabled);
        }
        return config.staminaEnabled;
    }

    private WallrunConfig buildEffectiveConfig(UUID id) {
        WallrunConfig effective = copyConfig(config);
        Map<String, Object> overrides = playerOverrides.get(id);
        if (overrides == null || overrides.isEmpty()) {
            return effective;
        }
        for (Map.Entry<String, Object> entry : overrides.entrySet()) {
            String key = entry.getKey();
            Object value = entry.getValue();
            switch (key) {
                case "wallrun.speed" -> effective.wallrunSpeed = toDouble(value, effective.wallrunSpeed);
                case "wallrun.push" -> effective.wallrunPush = toDouble(value, effective.wallrunPush);
                case "wallrun.wall_check_distance" -> effective.wallCheckDistance =
                        toDouble(value, effective.wallCheckDistance);
                case "wallrun.move_threshold_sq" -> effective.moveThresholdSq =
                        toDouble(value, effective.moveThresholdSq);
                case "wallrun.dir_threshold_sq" -> effective.dirThresholdSq =
                        toDouble(value, effective.dirThresholdSq);
                case "wallrun.forward_dot_threshold" -> effective.forwardDotThreshold =
                        toDouble(value, effective.forwardDotThreshold);
                case "wallrun.sprint_jump_window_ms" -> effective.sprintJumpWindowMs =
                        toLong(value, effective.sprintJumpWindowMs);
                case "wallrun.move_grace_ms" -> effective.moveGraceMs =
                        toLong(value, effective.moveGraceMs);
                case "wallrun.wallrun_jump_cooldown_ms" -> effective.wallrunJumpCooldownMs =
                        toLong(value, effective.wallrunJumpCooldownMs);
                case "wallrun.max_duration_ms" -> effective.wallrunMaxDurationMs =
                        toLong(value, effective.wallrunMaxDurationMs);
                case "wallrun.fall_damage_grace_ms" -> effective.fallDamageGraceMs =
                        toLong(value, effective.fallDamageGraceMs);
                case "wallrun.stamina_enabled" -> effective.staminaEnabled =
                        toBoolean(value, effective.staminaEnabled);
                case "wallrun.jump_boost_y" -> effective.jumpBoostY =
                        toDouble(value, effective.jumpBoostY);
                case "wallrun.wallrun_jump_push" -> effective.wallrunJumpPush =
                        toDouble(value, effective.wallrunJumpPush);
                case "wallrun.regrab_radius" -> effective.regrabRadius =
                        toDouble(value, effective.regrabRadius);
                case "wallrun.same_wall_dot" -> effective.sameWallDot =
                        toDouble(value, effective.sameWallDot);
                default -> {
                }
            }
        }
        return effective;
    }

    private void openMainMenu(Player player) {
        GuiHolder holder = new GuiHolder(GuiType.MAIN, 0, null, null, null);
        Inventory inventory = getServer().createInventory(holder, 27, ChatColor.DARK_AQUA + "Wallrun Menu");
        holder.setInventory(inventory);
        UUID id = player.getUniqueId();
        WallrunState state = states.get(id);
        boolean active = state != null && state.activeWallrun;
        boolean enabled = !disabledPlayers.contains(id);
        boolean staminaEnabled = isStaminaEnabledFor(player);
        boolean displayDisabled = staminaDisplayDisabled.contains(id);
        StaminaDisplay displayMode = staminaDisplay;
        Object displayOverride = getOverrideValue(id, "wallrun.stamina_display");
        if (displayOverride != null) {
            displayMode = StaminaDisplay.from(String.valueOf(displayOverride));
        }
        String displayName = displayMode.name().toLowerCase(Locale.ROOT);
        inventory.setItem(10, menuItem(Material.PAPER, ChatColor.GOLD + "Status",
                List.of(
                        ChatColor.GRAY + "Wallrun: " + (active ? "active" : "inactive"),
                        ChatColor.GRAY + "Toggle: " + (enabled ? "enabled" : "disabled"),
                        ChatColor.GRAY + "Stamina: " + (staminaEnabled ? "enabled" : "disabled")
                                + ", " + (displayDisabled ? "display off" : displayName)
                )));
        inventory.setItem(11, menuItem(enabled ? Material.LIME_DYE : Material.RED_DYE,
                enabled ? ChatColor.GREEN + "Wallrun enabled" : ChatColor.RED + "Wallrun disabled",
                List.of(ChatColor.GRAY + "Click to toggle")));
        inventory.setItem(12, menuItem(Material.EXPERIENCE_BOTTLE, ChatColor.AQUA + "Stamina display",
                List.of(
                        ChatColor.GRAY + "Status: " + (displayDisabled ? "disabled" : "enabled"),
                        ChatColor.GRAY + "Mode: " + displayName,
                        ChatColor.GRAY + "Click to toggle"
                )));
        inventory.setItem(13, menuItem(Material.BOOK, ChatColor.YELLOW + "Your config",
                List.of(ChatColor.GRAY + "Click to edit")));
        if (hasAdminMenuPermission(player)) {
            inventory.setItem(14, menuItem(Material.COMMAND_BLOCK, ChatColor.LIGHT_PURPLE + "Admin menu",
                    List.of(ChatColor.GRAY + "Click to open")));
        }
        if (player.hasPermission("wallrun.reload")) {
            inventory.setItem(15, menuItem(Material.REPEATER, ChatColor.YELLOW + "Reload config",
                    List.of(ChatColor.GRAY + "Click to reload")));
        }
        if (canUseSetup(player)) {
            inventory.setItem(16, menuItem(Material.COMPASS, ChatColor.AQUA + "Setup wizard",
                    List.of(ChatColor.GRAY + "Click to walk through setup")));
        }
        fillEmpty(inventory, Material.GRAY_STAINED_GLASS_PANE);
        player.openInventory(inventory);
    }

    private void openAdminMenu(Player player) {
        GuiHolder holder = new GuiHolder(GuiType.ADMIN_MAIN, 0, null, null, null);
        Inventory inventory = getServer().createInventory(holder, 27, ChatColor.DARK_PURPLE + "Admin Menu");
        holder.setInventory(inventory);
        inventory.setItem(11, menuItem(Material.BOOKSHELF, ChatColor.GOLD + "Global config",
                List.of(ChatColor.GRAY + "Click to edit")));
        inventory.setItem(13, menuItem(Material.PLAYER_HEAD, ChatColor.AQUA + "Player config",
                List.of(ChatColor.GRAY + "Click to select player")));
        if (player.hasPermission("wallrun.reload")) {
            inventory.setItem(15, menuItem(Material.REPEATER, ChatColor.YELLOW + "Reload config",
                    List.of(ChatColor.GRAY + "Click to reload")));
        }
        if (canUseSetup(player)) {
            inventory.setItem(14, menuItem(Material.COMPASS, ChatColor.AQUA + "Setup wizard",
                    List.of(ChatColor.GRAY + "Click to walk through setup")));
        }
        inventory.setItem(16, menuItem(Material.ARROW, ChatColor.GRAY + "Back",
                List.of(ChatColor.GRAY + "Return to main menu")));
        fillEmpty(inventory, Material.GRAY_STAINED_GLASS_PANE);
        player.openInventory(inventory);
    }

    private void openPlayerSelectMenu(Player player, int page) {
        List<Player> online = getServer().getOnlinePlayers().stream()
                .map(Player.class::cast)
                .sorted((a, b) -> a.getName().compareToIgnoreCase(b.getName()))
                .toList();
        GuiHolder holder = new GuiHolder(GuiType.PLAYER_SELECT, page, null, null, null);
        Inventory inventory = getServer().createInventory(holder, GUI_CONFIG_SIZE, ChatColor.DARK_AQUA + "Select Player");
        holder.setInventory(inventory);
        int start = page * GUI_PAGE_SIZE;
        for (int i = 0; i < GUI_PAGE_SIZE; i++) {
            int index = start + i;
            if (index >= online.size()) {
                break;
            }
            Player target = online.get(index);
            inventory.setItem(i, playerHeadItem(target, ChatColor.YELLOW + target.getName(),
                    List.of(ChatColor.GRAY + "Click to edit")));
        }
        if (page > 0) {
            inventory.setItem(45, menuItem(Material.ARROW, ChatColor.GRAY + "Previous page",
                    List.of(ChatColor.GRAY + "Page " + page)));
        }
        if (start + GUI_PAGE_SIZE < online.size()) {
            inventory.setItem(53, menuItem(Material.ARROW, ChatColor.GRAY + "Next page",
                    List.of(ChatColor.GRAY + "Page " + (page + 2))));
        }
        inventory.setItem(49, menuItem(Material.ARROW, ChatColor.GRAY + "Back",
                List.of(ChatColor.GRAY + "Return to admin menu")));
        inventory.setItem(50, menuItem(Material.NAME_TAG, ChatColor.AQUA + "Enter player name",
                List.of(ChatColor.GRAY + "Click to type a name")));
        fillEmpty(inventory, Material.GRAY_STAINED_GLASS_PANE);
        player.openInventory(inventory);
    }

    private void openConfigMenu(Player viewer, ConfigScope scope, UUID targetId, String targetName, int page) {
        String title = switch (scope) {
            case SELF -> ChatColor.DARK_AQUA + "Config: You";
            case GLOBAL -> ChatColor.DARK_PURPLE + "Config: Global";
            case PLAYER -> ChatColor.DARK_PURPLE + "Config: " + (targetName == null ? "Player" : targetName);
        };
        GuiHolder holder = new GuiHolder(GuiType.CONFIG, page, scope, targetId, targetName);
        Inventory inventory = getServer().createInventory(holder, GUI_CONFIG_SIZE, title);
        holder.setInventory(inventory);
        ConfigEntry[] entries = ConfigEntry.values();
        int start = page * GUI_PAGE_SIZE;
        for (int i = 0; i < GUI_PAGE_SIZE; i++) {
            int index = start + i;
            if (index >= entries.length) {
                break;
            }
            ConfigEntry entry = entries[index];
            inventory.setItem(i, configEntryItem(viewer, scope, targetId, entry));
        }
        if (page > 0) {
            inventory.setItem(45, menuItem(Material.ARROW, ChatColor.GRAY + "Previous page",
                    List.of(ChatColor.GRAY + "Page " + page)));
        }
        if (start + GUI_PAGE_SIZE < entries.length) {
            inventory.setItem(53, menuItem(Material.ARROW, ChatColor.GRAY + "Next page",
                    List.of(ChatColor.GRAY + "Page " + (page + 2))));
        }
        inventory.setItem(49, menuItem(Material.ARROW, ChatColor.GRAY + "Back",
                List.of(ChatColor.GRAY + "Return to menu")));
        if (scope != ConfigScope.GLOBAL) {
            Material mat = viewer.hasPermission("wallrun.config.*") ? Material.BARRIER : Material.GRAY_STAINED_GLASS_PANE;
            String name = ChatColor.RED + "Reset all overrides";
            List<String> lore = viewer.hasPermission("wallrun.config.*")
                    ? List.of(ChatColor.GRAY + "Click to clear all overrides")
                    : List.of(ChatColor.GRAY + "Requires wallrun.config.*");
            inventory.setItem(50, menuItem(mat, name, lore));
        }
        inventory.setItem(48, menuItem(Material.BOOK, ChatColor.YELLOW + "Controls",
                List.of(
                        ChatColor.GRAY + "Left click: set value",
                        ChatColor.GRAY + "Right click: reset override"
                )));
        fillEmpty(inventory, Material.BLACK_STAINED_GLASS_PANE);
        viewer.openInventory(inventory);
    }

    private void handleMainMenuClick(Player player, int slot) {
        switch (slot) {
            case 10 -> sendStatus(player);
            case 11 -> {
                if (disabledPlayers.contains(player.getUniqueId())) {
                    if (!player.hasPermission("wallrun.toggle.on")) {
                        player.sendMessage("You do not have permission to use Wallrun.");
                        return;
                    }
                    disabledPlayers.remove(player.getUniqueId());
                    player.sendMessage("Wallrun enabled.");
                } else {
                    if (!player.hasPermission("wallrun.toggle.off")) {
                        player.sendMessage("You do not have permission to use Wallrun.");
                        return;
                    }
                    disabledPlayers.add(player.getUniqueId());
                    player.sendMessage("Wallrun disabled.");
                }
                openMainMenu(player);
            }
            case 12 -> {
                if (staminaDisplayDisabled.contains(player.getUniqueId())) {
                    staminaDisplayDisabled.remove(player.getUniqueId());
                    WallrunState state = states.get(player.getUniqueId());
                    if (state != null) {
                        updateStaminaDisplay(player, state);
                    }
                    player.sendMessage("Stamina display enabled.");
                } else {
                    staminaDisplayDisabled.add(player.getUniqueId());
                    hideStaminaDisplay(player);
                    player.sendMessage("Stamina display disabled.");
                }
                openMainMenu(player);
            }
            case 13 -> openConfigMenu(player, ConfigScope.SELF, player.getUniqueId(), player.getName(), 0);
            case 14 -> {
                if (hasAdminMenuPermission(player)) {
                    openAdminMenu(player);
                } else {
                    player.sendMessage("You do not have permission for this menu.");
                }
            }
            case 15 -> {
                if (!player.hasPermission("wallrun.reload")) {
                    player.sendMessage("You do not have permission for this command.");
                    return;
                }
                reloadConfig();
                loadConfig();
                refreshEngines();
                scheduleUpdateCheck(true, null);
                player.sendMessage("Wallrun configuration reloaded.");
                openMainMenu(player);
            }
            case 16 -> {
                if (canUseSetup(player)) {
                    openSetupMenu(player, SetupPage.INTRO);
                } else {
                    player.sendMessage("You do not have permission for this menu.");
                }
            }
            default -> {
            }
        }
    }

    private void handleAdminMenuClick(Player player, int slot) {
        switch (slot) {
            case 11 -> openConfigMenu(player, ConfigScope.GLOBAL, null, null, 0);
            case 13 -> {
                if (!player.hasPermission("wallrun.config.player")) {
                    player.sendMessage("You do not have permission for this setting.");
                    return;
                }
                openPlayerSelectMenu(player, 0);
            }
            case 14 -> {
                if (canUseSetup(player)) {
                    openSetupMenu(player, SetupPage.INTRO);
                } else {
                    player.sendMessage("You do not have permission for this menu.");
                }
            }
            case 15 -> {
                if (!player.hasPermission("wallrun.reload")) {
                    player.sendMessage("You do not have permission for this command.");
                    return;
                }
                reloadConfig();
                loadConfig();
                refreshEngines();
                scheduleUpdateCheck(true, null);
                player.sendMessage("Wallrun configuration reloaded.");
                openAdminMenu(player);
            }
            case 16 -> openMainMenu(player);
            default -> {
            }
        }
    }

    private void handlePlayerSelectClick(Player player, int slot, int page) {
        List<Player> online = getServer().getOnlinePlayers().stream()
                .map(Player.class::cast)
                .sorted((a, b) -> a.getName().compareToIgnoreCase(b.getName()))
                .toList();
        int start = page * GUI_PAGE_SIZE;
        if (slot >= 0 && slot < GUI_PAGE_SIZE) {
            int index = start + slot;
            if (index < online.size()) {
                Player target = online.get(index);
                openConfigMenu(player, ConfigScope.PLAYER, target.getUniqueId(), target.getName(), 0);
            }
            return;
        }
        if (slot == 45 && page > 0) {
            openPlayerSelectMenu(player, page - 1);
        } else if (slot == 53 && start + GUI_PAGE_SIZE < online.size()) {
            openPlayerSelectMenu(player, page + 1);
        } else if (slot == 49) {
            openAdminMenu(player);
        } else if (slot == 50) {
            pendingInputs.put(player.getUniqueId(), PendingInput.playerSelect());
            player.closeInventory();
            player.sendMessage("Type a player name to edit, or type 'cancel' to stop.");
        }
    }

    private void handleConfigMenuClick(Player player, int slot, ClickType click, GuiHolder holder) {
        ConfigScope scope = holder.scope;
        if (scope == null) {
            return;
        }
        int start = holder.page * GUI_PAGE_SIZE;
        if (slot >= 0 && slot < GUI_PAGE_SIZE) {
            int index = start + slot;
            ConfigEntry[] entries = ConfigEntry.values();
            if (index >= entries.length) {
                return;
            }
            ConfigEntry entry = entries[index];
            if (!hasConfigPermission(player, entry.key)) {
                player.sendMessage("You do not have permission for this setting.");
                return;
            }
            if (scope == ConfigScope.PLAYER && !player.hasPermission("wallrun.config.player")) {
                player.sendMessage("You do not have permission for this setting.");
                return;
            }
            if (click != null && click.isRightClick()) {
                if (scope == ConfigScope.GLOBAL) {
                    return;
                }
                if (scope == ConfigScope.SELF) {
                    clearPlayerOverride(player.getUniqueId(), entry.key);
                    applyOverridesToPlayer(player);
                    player.sendMessage("Your config reset: " + entry.key);
                } else if (scope == ConfigScope.PLAYER && holder.targetId != null) {
                    clearPlayerOverride(holder.targetId, entry.key);
                    Player target = getServer().getPlayer(holder.targetId);
                    if (target != null) {
                        applyOverridesToPlayer(target);
                    }
                    player.sendMessage("Player config reset: " + entry.key);
                }
                openConfigMenu(player, scope, holder.targetId, holder.targetName, holder.page);
            } else {
                promptForConfigValue(player, scope, holder.targetId, holder.targetName, entry, holder.page);
            }
            return;
        }
        if (slot == 45 && holder.page > 0) {
            openConfigMenu(player, scope, holder.targetId, holder.targetName, holder.page - 1);
        } else if (slot == 53) {
            int total = ConfigEntry.values().length;
            if (start + GUI_PAGE_SIZE < total) {
                openConfigMenu(player, scope, holder.targetId, holder.targetName, holder.page + 1);
            }
        } else if (slot == 49) {
            switch (scope) {
                case SELF -> openMainMenu(player);
                case GLOBAL -> openAdminMenu(player);
                case PLAYER -> openPlayerSelectMenu(player, 0);
            }
        } else if (slot == 50 && scope != ConfigScope.GLOBAL) {
            if (!player.hasPermission("wallrun.config.*")) {
                player.sendMessage("You do not have permission for this setting.");
                return;
            }
            if (scope == ConfigScope.SELF) {
                clearPlayerOverrides(player.getUniqueId());
                applyOverridesToPlayer(player);
                player.sendMessage("Your config overrides reset.");
            } else if (scope == ConfigScope.PLAYER && holder.targetId != null) {
                clearPlayerOverrides(holder.targetId);
                Player target = getServer().getPlayer(holder.targetId);
                if (target != null) {
                    applyOverridesToPlayer(target);
                }
                player.sendMessage("Player config overrides reset.");
            }
            openConfigMenu(player, scope, holder.targetId, holder.targetName, holder.page);
        }
    }

    private void handlePendingInput(Player player, PendingInput pending, String message) {
        PendingInput current = pendingInputs.get(player.getUniqueId());
        if (current == null || current != pending) {
            return;
        }
        String trimmed = message == null ? "" : message.trim();
        if (trimmed.equalsIgnoreCase("cancel")) {
            pendingInputs.remove(player.getUniqueId());
            player.sendMessage("Input cancelled.");
            if (pending.type == PendingType.CONFIG_VALUE) {
                openConfigMenu(player, pending.scope, pending.targetId, pending.targetName, pending.page);
            } else if (pending.type == PendingType.PLAYER_SELECT) {
                openPlayerSelectMenu(player, 0);
            }
            return;
        }
        if (pending.type == PendingType.PLAYER_SELECT) {
            UUID targetId = resolveOfflineUuid(trimmed);
            if (targetId == null) {
                player.sendMessage("Unknown player: " + trimmed);
                return;
            }
            pendingInputs.remove(player.getUniqueId());
            openConfigMenu(player, ConfigScope.PLAYER, targetId, trimmed, 0);
            return;
        }
        if (pending.type == PendingType.CONFIG_VALUE && pending.entry != null) {
            if (!hasConfigPermission(player, pending.entry.key)) {
                pendingInputs.remove(player.getUniqueId());
                player.sendMessage("You do not have permission for this setting.");
                return;
            }
            if (pending.scope == ConfigScope.PLAYER && !player.hasPermission("wallrun.config.player")) {
                pendingInputs.remove(player.getUniqueId());
                player.sendMessage("You do not have permission for this setting.");
                return;
            }
            Object parsed = pending.entry.parseValue(trimmed);
            if (parsed == null) {
                player.sendMessage("Invalid value for " + pending.entry.key + ".");
                List<String> suggestions = pending.entry.suggestValues();
                if (!suggestions.isEmpty()) {
                    player.sendMessage("Examples: " + String.join(", ", suggestions));
                }
                return;
            }
            switch (pending.scope) {
                case GLOBAL -> {
                    getConfig().set(pending.entry.key, parsed);
                    saveConfig();
                    loadConfig();
                    refreshEngines();
                    player.sendMessage("Global config set: " + pending.entry.key + " = " + parsed);
                }
                case SELF -> {
                    setPlayerOverride(player.getUniqueId(), pending.entry, parsed);
                    applyOverridesToPlayer(player);
                    player.sendMessage("Your config set: " + pending.entry.key + " = " + parsed);
                }
                case PLAYER -> {
                    if (pending.targetId == null) {
                        player.sendMessage("Unknown player.");
                        return;
                    }
                    setPlayerOverride(pending.targetId, pending.entry, parsed);
                    Player target = getServer().getPlayer(pending.targetId);
                    if (target != null) {
                        applyOverridesToPlayer(target);
                    }
                    player.sendMessage("Player config set: " + pending.entry.key + " = " + parsed);
                }
            }
            pendingInputs.remove(player.getUniqueId());
            openConfigMenu(player, pending.scope, pending.targetId, pending.targetName, pending.page);
        }
    }

    private void promptForConfigValue(Player player, ConfigScope scope, UUID targetId,
                                      String targetName, ConfigEntry entry, int page) {
        PendingInput pending = PendingInput.configValue(scope, targetId, targetName, entry, page);
        pendingInputs.put(player.getUniqueId(), pending);
        player.closeInventory();
        player.sendMessage("Type a value for " + entry.key + " (type 'cancel' to stop).");
        List<String> suggestions = entry.suggestValues();
        if (!suggestions.isEmpty()) {
            player.sendMessage("Examples: " + String.join(", ", suggestions));
        }
    }

    private ItemStack configEntryItem(Player viewer, ConfigScope scope, UUID targetId, ConfigEntry entry) {
        boolean hasPermission = hasConfigPermission(viewer, entry.key);
        if (scope == ConfigScope.PLAYER && !viewer.hasPermission("wallrun.config.player")) {
            hasPermission = false;
        }
        Material material = hasPermission ? Material.PAPER : Material.GRAY_STAINED_GLASS_PANE;
        Object globalValue = getGlobalValue(entry);
        Object effectiveValue = globalValue;
        Object overrideValue = null;
        switch (scope) {
            case GLOBAL -> effectiveValue = globalValue;
            case SELF -> {
                overrideValue = getOverrideValue(viewer.getUniqueId(), entry.key);
                effectiveValue = getEffectiveValue(viewer.getUniqueId(), entry);
            }
            case PLAYER -> {
                if (targetId == null) {
                    effectiveValue = globalValue;
                } else {
                    overrideValue = getOverrideValue(targetId, entry.key);
                    effectiveValue = getEffectiveValue(targetId, entry);
                }
            }
        }
        List<String> lore = new java.util.ArrayList<>();
        lore.add(ChatColor.GRAY + "Current: " + String.valueOf(effectiveValue));
        if (scope != ConfigScope.GLOBAL) {
            lore.add(ChatColor.GRAY + "Global: " + String.valueOf(globalValue));
            lore.add(ChatColor.GRAY + "Override: " + (overrideValue == null ? "none" : overrideValue));
        }
        lore.add(ChatColor.GRAY + "Type: " + entry.type.name().toLowerCase(Locale.ROOT));
        if (hasPermission) {
            lore.add(ChatColor.GREEN + "Left click: set value");
            if (scope != ConfigScope.GLOBAL) {
                lore.add(ChatColor.YELLOW + "Right click: reset override");
            }
        } else {
            lore.add(ChatColor.RED + "No permission");
        }
        return menuItem(material, ChatColor.YELLOW + entry.key, lore);
    }

    private ItemStack menuItem(Material material, String name, List<String> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            if (lore != null && !lore.isEmpty()) {
                meta.setLore(lore);
            }
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack playerHeadItem(Player target, String name, List<String> lore) {
        ItemStack item = new ItemStack(Material.PLAYER_HEAD);
        ItemMeta meta = item.getItemMeta();
        if (meta instanceof SkullMeta skullMeta) {
            skullMeta.setOwningPlayer(target);
            skullMeta.setDisplayName(name);
            if (lore != null && !lore.isEmpty()) {
                skullMeta.setLore(lore);
            }
            item.setItemMeta(skullMeta);
        } else if (meta != null) {
            meta.setDisplayName(name);
            if (lore != null && !lore.isEmpty()) {
                meta.setLore(lore);
            }
            item.setItemMeta(meta);
        }
        return item;
    }

    private void openSetupMenu(Player player, SetupPage page) {
        SetupHolder holder = new SetupHolder(page);
        Inventory inventory = getServer().createInventory(holder, SETUP_SIZE, ChatColor.DARK_AQUA + "Setup Wizard");
        holder.setInventory(inventory);

        Map<Integer, SetupSetting> slotMap = new java.util.HashMap<>();
        switch (page) {
            case INTRO -> {
                inventory.setItem(11, menuItem(Material.BOOK, ChatColor.GOLD + "Welcome",
                        List.of(
                                ChatColor.GRAY + "This walkthrough sets up global config.",
                                ChatColor.GRAY + "Use Next to step through key settings."
                        )));
                inventory.setItem(15, menuItem(Material.COMPASS, ChatColor.AQUA + "Start setup",
                        List.of(ChatColor.GRAY + "Click Next to begin")));
            }
            case CORE -> addSetupSettings(player, inventory, slotMap, List.of(
                    SetupSetting.slider("wallrun.speed", "Wallrun speed",
                            "Horizontal speed while wallrunning.",
                            0.20D, 0.60D, 0.02D),
                    SetupSetting.slider("wallrun.push", "Wall push",
                            "Push away from the wall each tick.",
                            0.03D, 0.12D, 0.01D),
                    SetupSetting.slider("wallrun.wall_check_distance", "Wall check distance",
                            "How far to detect walls next to the player.",
                            0.30D, 0.60D, 0.05D),
                    SetupSetting.slider("wallrun.forward_dot_threshold", "Forward threshold",
                            "How strictly forward you must move.",
                            0.20D, 0.50D, 0.05D)
            ));
            case TIMING -> addSetupSettings(player, inventory, slotMap, List.of(
                    SetupSetting.sliderLong("wallrun.sprint_jump_window_ms", "Sprint jump window",
                            "Time after sprint jump to start a wallrun.",
                            800L, 2500L, 100L),
                    SetupSetting.sliderLong("wallrun.move_grace_ms", "Move grace time",
                            "Grace period after you stop moving forward.",
                            300L, 1500L, 100L),
                    SetupSetting.sliderLong("wallrun.wallrun_jump_cooldown_ms", "Walljump cooldown",
                            "Cooldown after a walljump before wallrunning again.",
                            150L, 800L, 50L),
                    SetupSetting.sliderLong("wallrun.max_duration_ms", "Max wallrun duration",
                            "Stamina drain length per wallrun.",
                            1200L, 4000L, 100L),
                    SetupSetting.sliderLong("wallrun.fall_damage_grace_ms", "Fall damage grace",
                            "Time after wallrun where fall damage is cancelled.",
                            300L, 1500L, 100L)
            ));
            case STAMINA -> addSetupSettings(player, inventory, slotMap, List.of(
                    SetupSetting.toggle("wallrun.stamina_enabled", "Stamina enabled",
                            "Limit wallrun by stamina duration."),
                    SetupSetting.enumSetting("wallrun.stamina_display", "Stamina display",
                            "Where stamina is shown to players.",
                            List.of("title", "bossbar", "none"))
            ));
            case JUMP -> addSetupSettings(player, inventory, slotMap, List.of(
                    SetupSetting.slider("wallrun.jump_boost_y", "Jump boost Y",
                            "Upward boost when walljumping.",
                            0.20D, 0.60D, 0.05D),
                    SetupSetting.slider("wallrun.wallrun_jump_push", "Walljump push",
                            "Horizontal push on walljump.",
                            0.60D, 2.00D, 0.10D),
                    SetupSetting.slider("wallrun.regrab_radius", "Regrab radius",
                            "Block re-grabbing the same wall after a jump.",
                            2.0D, 4.0D, 0.25D),
                    SetupSetting.slider("wallrun.same_wall_dot", "Same wall dot",
                            "How strict 'same wall' detection is.",
                            0.70D, 0.95D, 0.05D)
            ));
            case EFFECTS -> addSetupSettings(player, inventory, slotMap, List.of(
                    SetupSetting.toggle("sounds.enabled", "Wallrun sounds",
                            "Enable all wallrun sounds."),
                    SetupSetting.slider("sounds.wallrun_start.volume", "Start sound volume",
                            "Volume when wallrun starts.",
                            0.30D, 1.20D, 0.10D),
                    SetupSetting.slider("sounds.wallrun_jump_main.volume", "Jump sound volume",
                            "Volume of the main walljump sound.",
                            0.40D, 1.40D, 0.10D),
                    SetupSetting.sliderInt("particles.wallrun_jump.count", "Jump particles",
                            "How many particles spawn on walljump.",
                            6, 24, 2),
                    SetupSetting.slider("particles.wallrun_jump.speed", "Particle speed",
                            "Speed of jump particles.",
                            0.01D, 0.05D, 0.005D)
            ));
            case UPDATE -> addSetupSettings(player, inventory, slotMap, List.of(
                    SetupSetting.toggle("update_check.enabled", "Update check",
                            "Enable Modrinth update checks."),
                    SetupSetting.toggle("update_check.notify_ops_on_join", "Notify ops on join",
                            "Notify ops when they join."),
                    SetupSetting.toggle("update_check.notify_on_startup", "Notify on startup",
                            "Log updates during server start."),
                    SetupSetting.enumSetting("update_check.channel", "Update channel",
                            "Release channel for update checks.",
                            List.of("release", "beta", "alpha")),
                    SetupSetting.sliderLong("update_check.interval_minutes", "Check interval (min)",
                            "Minimum time between update checks.",
                            30L, 360L, 30L)
            ));
            case PRESETS -> {
                inventory.setItem(11, menuItem(Material.FEATHER, ChatColor.AQUA + "Smooth",
                        List.of(
                                ChatColor.GRAY + "Longer grace, easier wall checks",
                                ChatColor.GRAY + "Best for cinematic movement"
                        )));
                inventory.setItem(13, menuItem(Material.IRON_BOOTS, ChatColor.YELLOW + "Balanced",
                        List.of(
                                ChatColor.GRAY + "Default feel with stable control"
                        )));
                inventory.setItem(15, menuItem(Material.RABBIT_FOOT, ChatColor.GREEN + "Snappy",
                        List.of(
                                ChatColor.GRAY + "Quick response, tighter timing",
                                ChatColor.GRAY + "Best for advanced play"
                        )));
            }
            case FINISH -> {
                inventory.setItem(13, menuItem(Material.EMERALD_BLOCK, ChatColor.GREEN + "Setup complete",
                        List.of(ChatColor.GRAY + "All changes are saved globally.")));
            }
        }

        inventory.setItem(45, menuItem(Material.ARROW, ChatColor.GRAY + "Back",
                List.of(ChatColor.GRAY + "Previous step")));
        inventory.setItem(53, menuItem(Material.ARROW, ChatColor.GRAY + "Next",
                List.of(ChatColor.GRAY + "Next step")));
        inventory.setItem(49, menuItem(Material.BARRIER, ChatColor.RED + "Exit",
                List.of(ChatColor.GRAY + "Close the setup wizard")));
        inventory.setItem(47, menuItem(Material.MAP, ChatColor.YELLOW + "Step: " + page.name().toLowerCase(Locale.ROOT),
                List.of(ChatColor.GRAY + "Use Back/Next to navigate")));

        fillEmpty(inventory, Material.BLACK_STAINED_GLASS_PANE);
        setupSessions.put(player.getUniqueId(), new SetupSession(page, slotMap));
        player.openInventory(inventory);
    }

    private void addSetupSettings(Player player, Inventory inventory, Map<Integer, SetupSetting> slotMap,
                                  List<SetupSetting> settings) {
        int[] slots = new int[] { 10, 12, 14, 16, 28, 30, 32, 34 };
        for (int i = 0; i < settings.size() && i < slots.length; i++) {
            int slot = slots[i];
            SetupSetting setting = settings.get(i);
            inventory.setItem(slot, setupSettingItem(player, setting));
            slotMap.put(slot, setting);
        }
    }

    private ItemStack setupSettingItem(Player player, SetupSetting setting) {
        switch (setting.type) {
            case BOOLEAN -> {
                boolean enabled = getConfig().getBoolean(setting.key);
                Material mat = enabled ? Material.LIME_DYE : Material.RED_DYE;
                String status = enabled ? "enabled" : "disabled";
                return menuItem(mat, ChatColor.AQUA + setting.label,
                        List.of(
                                ChatColor.GRAY + setting.description,
                                ChatColor.GRAY + "Status: " + status,
                                ChatColor.GRAY + "Click to toggle"
                        ));
            }
            case ENUM -> {
                String current = getConfig().getString(setting.key, "");
                return menuItem(Material.PAINTING, ChatColor.AQUA + setting.label,
                        List.of(
                                ChatColor.GRAY + setting.description,
                                ChatColor.GRAY + "Current: " + current,
                                ChatColor.GRAY + "Click to cycle"
                        ));
            }
            case DOUBLE -> {
                double value = getConfig().getDouble(setting.key, setting.min);
                return sliderItem(setting.label, setting.description, value, setting.min, setting.max, setting.step);
            }
            case INT -> {
                int value = getConfig().getInt(setting.key, (int) setting.min);
                return sliderItem(setting.label, setting.description, value, setting.min, setting.max, setting.step);
            }
            case LONG -> {
                long value = getConfig().getLong(setting.key, (long) setting.min);
                return sliderItem(setting.label, setting.description, value, setting.min, setting.max, setting.step);
            }
            default -> {
                return menuItem(Material.BARRIER, ChatColor.RED + setting.label,
                        List.of(ChatColor.GRAY + "Unsupported setting"));
            }
        }
    }

    private ItemStack sliderItem(String label, String description, double value,
                                 double min, double max, double step) {
        double clamped = clamp(value, min, max);
        String bar = sliderBar(clamped, min, max, 10);
        return menuItem(Material.SLIME_BALL, ChatColor.AQUA + label,
                List.of(
                        ChatColor.GRAY + description,
                        ChatColor.GRAY + "Value: " + trimNumber(clamped),
                        ChatColor.GRAY + bar,
                        ChatColor.GRAY + "Left/Right: " + trimNumber(step),
                        ChatColor.GRAY + "Shift: x5"
                ));
    }

    private void handleSetupClick(Player player, SetupPage page, int slot, ClickType click) {
        SetupSession session = setupSessions.get(player.getUniqueId());
        if (session == null || session.page != page) {
            openSetupMenu(player, page);
            return;
        }
        if (slot == 49) {
            player.closeInventory();
            return;
        }
        if (slot == 45) {
            openSetupMenu(player, previousSetupPage(page));
            return;
        }
        if (slot == 53) {
            openSetupMenu(player, nextSetupPage(page));
            return;
        }
        if (page == SetupPage.PRESETS) {
            if (slot == 11) {
                applyPreset("smooth");
                player.sendMessage("Preset applied: Smooth");
                openSetupMenu(player, page);
            } else if (slot == 13) {
                applyPreset("balanced");
                player.sendMessage("Preset applied: Balanced");
                openSetupMenu(player, page);
            } else if (slot == 15) {
                applyPreset("snappy");
                player.sendMessage("Preset applied: Snappy");
                openSetupMenu(player, page);
            }
            return;
        }
        SetupSetting setting = session.slotMap.get(slot);
        if (setting == null) {
            return;
        }
        switch (setting.type) {
            case BOOLEAN -> {
                boolean current = getConfig().getBoolean(setting.key);
                setGlobalConfig(setting.key, !current);
                openSetupMenu(player, page);
            }
            case ENUM -> {
                List<String> values = setting.enumValues;
                if (values.isEmpty()) {
                    return;
                }
                String current = getConfig().getString(setting.key, values.get(0));
                int index = values.indexOf(current);
                int nextIndex = index < 0 ? 0 : (index + 1) % values.size();
                setGlobalConfig(setting.key, values.get(nextIndex));
                openSetupMenu(player, page);
            }
            case DOUBLE, INT, LONG -> {
                boolean increase = click == ClickType.LEFT || click == ClickType.SHIFT_LEFT;
                boolean decrease = click == ClickType.RIGHT || click == ClickType.SHIFT_RIGHT;
                if (!increase && !decrease) {
                    return;
                }
                double step = setting.step;
                if (click == ClickType.SHIFT_LEFT || click == ClickType.SHIFT_RIGHT) {
                    step *= 5.0D;
                }
                double currentValue = getConfig().getDouble(setting.key, setting.min);
                double next = increase ? currentValue + step : currentValue - step;
                next = clamp(next, setting.min, setting.max);
                Object valueToSet = switch (setting.type) {
                    case INT -> (int) Math.round(next);
                    case LONG -> (long) Math.round(next);
                    default -> next;
                };
                setGlobalConfig(setting.key, valueToSet);
                openSetupMenu(player, page);
            }
            default -> {
            }
        }
    }

    private void applyPreset(String name) {
        switch (name) {
            case "smooth" -> {
                setGlobalConfig("wallrun.speed", 0.34D);
                setGlobalConfig("wallrun.push", 0.07D);
                setGlobalConfig("wallrun.wall_check_distance", 0.50D);
                setGlobalConfig("wallrun.forward_dot_threshold", 0.25D);
                setGlobalConfig("wallrun.sprint_jump_window_ms", 2000L);
                setGlobalConfig("wallrun.move_grace_ms", 1200L);
                setGlobalConfig("wallrun.wallrun_jump_cooldown_ms", 250L);
                setGlobalConfig("wallrun.max_duration_ms", 3200L);
                setGlobalConfig("wallrun.fall_damage_grace_ms", 1200L);
            }
            case "snappy" -> {
                setGlobalConfig("wallrun.speed", 0.48D);
                setGlobalConfig("wallrun.push", 0.10D);
                setGlobalConfig("wallrun.wall_check_distance", 0.35D);
                setGlobalConfig("wallrun.forward_dot_threshold", 0.40D);
                setGlobalConfig("wallrun.sprint_jump_window_ms", 1200L);
                setGlobalConfig("wallrun.move_grace_ms", 600L);
                setGlobalConfig("wallrun.wallrun_jump_cooldown_ms", 200L);
                setGlobalConfig("wallrun.max_duration_ms", 2000L);
                setGlobalConfig("wallrun.fall_damage_grace_ms", 700L);
            }
            default -> {
                setGlobalConfig("wallrun.speed", 0.38D);
                setGlobalConfig("wallrun.push", 0.08D);
                setGlobalConfig("wallrun.wall_check_distance", 0.40D);
                setGlobalConfig("wallrun.forward_dot_threshold", 0.30D);
                setGlobalConfig("wallrun.sprint_jump_window_ms", 1500L);
                setGlobalConfig("wallrun.move_grace_ms", 1000L);
                setGlobalConfig("wallrun.wallrun_jump_cooldown_ms", 300L);
                setGlobalConfig("wallrun.max_duration_ms", 2500L);
                setGlobalConfig("wallrun.fall_damage_grace_ms", 1000L);
            }
        }
    }

    private void setGlobalConfig(String key, Object value) {
        getConfig().set(key, value);
        saveConfig();
        loadConfig();
        refreshEngines();
    }

    private SetupPage nextSetupPage(SetupPage page) {
        return switch (page) {
            case INTRO -> SetupPage.CORE;
            case CORE -> SetupPage.TIMING;
            case TIMING -> SetupPage.STAMINA;
            case STAMINA -> SetupPage.JUMP;
            case JUMP -> SetupPage.EFFECTS;
            case EFFECTS -> SetupPage.UPDATE;
            case UPDATE -> SetupPage.PRESETS;
            case PRESETS -> SetupPage.FINISH;
            case FINISH -> SetupPage.FINISH;
        };
    }

    private SetupPage previousSetupPage(SetupPage page) {
        return switch (page) {
            case INTRO -> SetupPage.INTRO;
            case CORE -> SetupPage.INTRO;
            case TIMING -> SetupPage.CORE;
            case STAMINA -> SetupPage.TIMING;
            case JUMP -> SetupPage.STAMINA;
            case EFFECTS -> SetupPage.JUMP;
            case UPDATE -> SetupPage.EFFECTS;
            case PRESETS -> SetupPage.UPDATE;
            case FINISH -> SetupPage.PRESETS;
        };
    }

    private String sliderBar(double value, double min, double max, int segments) {
        double ratio = (value - min) / Math.max(0.0001D, (max - min));
        int filled = (int) Math.round(ratio * segments);
        StringBuilder builder = new StringBuilder();
        builder.append(ChatColor.DARK_GRAY).append('[');
        for (int i = 0; i < segments; i++) {
            if (i < filled) {
                builder.append(ChatColor.GREEN).append('|');
            } else {
                builder.append(ChatColor.GRAY).append('.');
            }
        }
        builder.append(ChatColor.DARK_GRAY).append(']');
        return builder.toString();
    }

    private double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    private String trimNumber(double value) {
        if (Math.abs(value - Math.round(value)) < 0.0001D) {
            return String.valueOf((long) Math.round(value));
        }
        return String.format(Locale.ROOT, "%.3f", value).replaceAll("0+$", "").replaceAll("\\.$", "");
    }

    private void fillEmpty(Inventory inventory, Material material) {
        ItemStack filler = new ItemStack(material);
        ItemMeta meta = filler.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ChatColor.DARK_GRAY + "");
            filler.setItemMeta(meta);
        }
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            if (inventory.getItem(slot) == null) {
                inventory.setItem(slot, filler);
            }
        }
    }

    private WallrunConfig getEffectiveConfig(UUID id) {
        WallrunConfig cached = playerConfigs.get(id);
        if (cached != null) {
            return cached;
        }
        if (!playerOverrides.containsKey(id)) {
            return config;
        }
        WallrunConfig effective = buildEffectiveConfig(id);
        playerConfigs.put(id, effective);
        return effective;
    }

    private WallrunConfig copyConfig(WallrunConfig source) {
        WallrunConfig copy = new WallrunConfig();
        copy.moveThresholdSq = source.moveThresholdSq;
        copy.dirThresholdSq = source.dirThresholdSq;
        copy.forwardDotThreshold = source.forwardDotThreshold;
        copy.wallCheckDistance = source.wallCheckDistance;
        copy.wallrunSpeed = source.wallrunSpeed;
        copy.wallrunPush = source.wallrunPush;
        copy.sprintJumpWindowMs = source.sprintJumpWindowMs;
        copy.moveGraceMs = source.moveGraceMs;
        copy.wallrunJumpCooldownMs = source.wallrunJumpCooldownMs;
        copy.wallrunMaxDurationMs = source.wallrunMaxDurationMs;
        copy.fallDamageGraceMs = source.fallDamageGraceMs;
        copy.staminaEnabled = source.staminaEnabled;
        copy.jumpBoostY = source.jumpBoostY;
        copy.wallrunJumpPush = source.wallrunJumpPush;
        copy.regrabRadius = source.regrabRadius;
        copy.sameWallDot = source.sameWallDot;
        return copy;
    }

    private void loadPlayerOverrides() {
        playerOverrides.clear();
        if (playerOverridesFile == null) {
            playerOverridesFile = new File(getDataFolder(), "players.yml");
        }
        if (!playerOverridesFile.exists()) {
            return;
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(playerOverridesFile);
        ConfigurationSection playersSection = yaml.getConfigurationSection("players");
        if (playersSection == null) {
            return;
        }
        for (String uuidText : playersSection.getKeys(false)) {
            UUID id;
            try {
                id = UUID.fromString(uuidText);
            } catch (IllegalArgumentException ex) {
                continue;
            }
            ConfigurationSection playerSection = playersSection.getConfigurationSection(uuidText);
            if (playerSection == null) {
                continue;
            }
            Map<String, Object> overrides = new ConcurrentHashMap<>();
            for (String key : playerSection.getKeys(false)) {
                ConfigEntry entry = ConfigEntry.byKey(key);
                if (entry == null) {
                    continue;
                }
                Object raw = playerSection.get(key);
                Object parsed = normalizeOverrideValue(entry, raw);
                if (parsed != null) {
                    overrides.put(entry.key, parsed);
                }
            }
            if (!overrides.isEmpty()) {
                playerOverrides.put(id, overrides);
            }
        }
    }

    private void savePlayerOverrides() {
        if (playerOverridesFile == null) {
            playerOverridesFile = new File(getDataFolder(), "players.yml");
        }
        if (!playerOverridesFile.getParentFile().exists()) {
            playerOverridesFile.getParentFile().mkdirs();
        }
        YamlConfiguration yaml = new YamlConfiguration();
        for (Map.Entry<UUID, Map<String, Object>> entry : playerOverrides.entrySet()) {
            String base = "players." + entry.getKey();
            for (Map.Entry<String, Object> valueEntry : entry.getValue().entrySet()) {
                yaml.set(base + "." + valueEntry.getKey(), valueEntry.getValue());
            }
        }
        try {
            yaml.save(playerOverridesFile);
        } catch (IOException ex) {
            getLogger().log(Level.WARNING, "Failed to save players.yml: {0}", ex.getMessage());
        }
    }

    private Object normalizeOverrideValue(ConfigEntry entry, Object raw) {
        if (raw == null) {
            return null;
        }
        switch (entry.type) {
            case BOOLEAN -> {
                if (raw instanceof Boolean) {
                    return raw;
                }
                return entry.parseValue(String.valueOf(raw));
            }
            case INT -> {
                if (raw instanceof Number number) {
                    return number.intValue();
                }
                return entry.parseValue(String.valueOf(raw));
            }
            case LONG -> {
                if (raw instanceof Number number) {
                    return number.longValue();
                }
                return entry.parseValue(String.valueOf(raw));
            }
            case DOUBLE -> {
                if (raw instanceof Number number) {
                    return number.doubleValue();
                }
                return entry.parseValue(String.valueOf(raw));
            }
            case STRING -> {
                return String.valueOf(raw);
            }
            default -> {
                return entry.parseValue(String.valueOf(raw));
            }
        }
    }

    private boolean toBoolean(Object raw, boolean fallback) {
        if (raw instanceof Boolean value) {
            return value;
        }
        if (raw instanceof String text) {
            String normalized = text.trim().toLowerCase(Locale.ROOT);
            if (normalized.equals("true") || normalized.equals("on") || normalized.equals("yes")) {
                return true;
            }
            if (normalized.equals("false") || normalized.equals("off") || normalized.equals("no")) {
                return false;
            }
        }
        return fallback;
    }

    private int toInt(Object raw, int fallback) {
        if (raw instanceof Number number) {
            return number.intValue();
        }
        if (raw instanceof String text) {
            try {
                return Integer.parseInt(text.trim());
            } catch (NumberFormatException ignored) {
            }
        }
        return fallback;
    }

    private long toLong(Object raw, long fallback) {
        if (raw instanceof Number number) {
            return number.longValue();
        }
        if (raw instanceof String text) {
            try {
                return Long.parseLong(text.trim());
            } catch (NumberFormatException ignored) {
            }
        }
        return fallback;
    }

    private double toDouble(Object raw, double fallback) {
        if (raw instanceof Number number) {
            return number.doubleValue();
        }
        if (raw instanceof String text) {
            try {
                return Double.parseDouble(text.trim());
            } catch (NumberFormatException ignored) {
            }
        }
        return fallback;
    }

    private String toStringValue(Object raw, String fallback) {
        if (raw == null) {
            return fallback;
        }
        return String.valueOf(raw);
    }

    private <E> E toEnumValue(Object raw, Class<E> enumType, E fallback) {
        if (raw == null) {
            return fallback;
        }
        if (enumType.isInstance(raw)) {
            return enumType.cast(raw);
        }
        if (raw instanceof String text) {
            String normalized = text.trim().toUpperCase(Locale.ROOT);
            if (enumType.isEnum()) {
                try {
                    @SuppressWarnings({ "rawtypes", "unchecked" })
                    Enum<?> value = Enum.valueOf((Class) enumType, normalized);
                    if (enumType.isInstance(value)) {
                        return enumType.cast(value);
                    }
                } catch (IllegalArgumentException ignored) {
                }
            }
            if (OldEnum.class.isAssignableFrom(enumType)) {
                try {
                    Object value = enumType.getMethod("valueOf", String.class).invoke(null, normalized);
                    if (enumType.isInstance(value)) {
                        return enumType.cast(value);
                    }
                } catch (ReflectiveOperationException ignored) {
                }
            }
        }
        return fallback;
    }

    private boolean getEffectiveBoolean(Player player, String key, boolean fallback) {
        Object override = getOverrideValue(player.getUniqueId(), key);
        return override == null ? fallback : toBoolean(override, fallback);
    }

    private int getEffectiveInt(Player player, String key, int fallback) {
        Object override = getOverrideValue(player.getUniqueId(), key);
        return override == null ? fallback : toInt(override, fallback);
    }

    private double getEffectiveDouble(Player player, String key, double fallback) {
        Object override = getOverrideValue(player.getUniqueId(), key);
        return override == null ? fallback : toDouble(override, fallback);
    }

    private String getEffectiveString(Player player, String key, String fallback) {
        Object override = getOverrideValue(player.getUniqueId(), key);
        return override == null ? fallback : toStringValue(override, fallback);
    }

    private <E> E getEffectiveEnum(Player player, String key, Class<E> enumType, E fallback) {
        Object override = getOverrideValue(player.getUniqueId(), key);
        return override == null ? fallback : toEnumValue(override, enumType, fallback);
    }

    @EventHandler
    public void onPlayerMove(PlayerMoveEvent event) {
        Location to = event.getTo();
        if (to == null) {
            return;
        }
        Location from = event.getFrom();
        if (from.getX() == to.getX()
                && from.getY() == to.getY()
                && from.getZ() == to.getZ()) {
            return;
        }
        Player player = event.getPlayer();
        UUID id = player.getUniqueId();
        WallrunState state = states.computeIfAbsent(id, ignored -> new WallrunState());
        boolean wasActive = state.activeWallrun;

        Boolean lastOnGroundValue = lastOnGround.get(id);
        boolean wasOnGround = lastOnGroundValue != null ? lastOnGroundValue : player.isOnGround();
        boolean isOnGround = player.isOnGround();
        boolean justJumpedFromGround = wasOnGround && !isOnGround;
        lastOnGround.put(id, isOnGround);

        Location playerLocation = player.getLocation();
        if (playerLocation == null) {
            return;
        }
        Vec3 position = toVec(playerLocation);
        Vec3 direction = toVec(playerLocation.getDirection());
        Vec3 velocity = toVec(player.getVelocity());
        Vec3 moveDelta = toDelta(from, to);
        Boolean storedForward = this.forwardInput.get(id);
        boolean forwardInputKnown = storedForward != null;
        boolean forwardInputValue;
        if (storedForward != null) {
            forwardInputValue = storedForward;
        } else {
            WallrunConfig effectiveConfig = getEffectiveConfig(id);
            forwardInputValue = isMovingForward(moveDelta, direction, effectiveConfig);
        }
        boolean canWallrun = player.hasPermission("wallrun.use") && !disabledPlayers.contains(id);

        WallrunInput input = new WallrunInput(
                position,
                direction,
                velocity,
                moveDelta,
                forwardInputValue,
                forwardInputKnown,
                canWallrun,
                isOnGround,
                justJumpedFromGround,
                player.isSprinting(),
                player.isFlying(),
                player.isGliding(),
                player.isSwimming(),
                player.isInsideVehicle(),
                false
        );

        WallrunWorld world = (x, y, z) -> isSolidAt(player.getWorld(), x, y, z);
        long nowMs = System.currentTimeMillis();
        WallrunEngine activeEngine = selectEngine(player);
        WallrunOutput output = activeEngine.update(nowMs, input, state, world);

        if (output.newVelocity != null) {
            player.setVelocity(toVector(output.newVelocity));
        }
        state.activeWallrun = output.activeWallrun;
        if (!wasActive && output.activeWallrun) {
            playWallrunStartSound(player);
        }
        updateStaminaDisplay(player, state);
    }

    @EventHandler
    public void onFallDamage(EntityDamageEvent event) {
        if (event.getCause() != EntityDamageEvent.DamageCause.FALL) {
            return;
        }
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        WallrunState state = states.get(player.getUniqueId());
        WallrunEngine activeEngine = selectEngine(player);
        if (state != null && activeEngine.shouldCancelFallDamage(System.currentTimeMillis(), state)) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        disabledPlayers.remove(id);
        states.remove(id);
        lastOnGround.remove(id);
        lastJumpInput.remove(id);
        forwardInput.remove(id);
        staminaDisplayDisabled.remove(id);
        pendingInputs.remove(id);
        setupSessions.remove(id);
        playerEngines.remove(id);
        playerConfigs.remove(id);
        BossBar bar = staminaBars.remove(id);
        if (bar != null) {
            bar.removeAll();
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        if (!updateCheckEnabled || !updateCheckNotifyOps) {
            return;
        }
        Player player = event.getPlayer();
        if (!player.isOp() && !player.hasPermission("wallrun.admin")) {
            return;
        }
        UpdateResult cached = updateResult;
        long nowMs = System.currentTimeMillis();
        if (cached != null && nowMs - cached.lastCheckMs <= updateCheckIntervalMs) {
            if (cached.updateAvailable) {
                sendUpdateMessage(player, cached);
            }
            return;
        }
        scheduleUpdateCheck(false, result -> {
            if (result.updateAvailable) {
                getServer().getScheduler().runTask(this, () -> {
                    if (player.isOnline()) {
                        sendUpdateMessage(player, result);
                    }
                });
            }
        });
    }

    private void ensureConfigDefaults() {
        saveDefaultConfig();
        reloadConfig();
        getConfig().options().copyDefaults(true);
        saveConfig();
    }

    private void loadConfig() {
        WallrunConfig defaults = WallrunConfig.defaults();
        config = new WallrunConfig();
        config.wallrunSpeed = getConfig().getDouble("wallrun.speed", defaults.wallrunSpeed);
        config.wallrunPush = getConfig().getDouble("wallrun.push", defaults.wallrunPush);
        config.wallCheckDistance = getConfig().getDouble("wallrun.wall_check_distance", defaults.wallCheckDistance);
        config.sprintJumpWindowMs = getConfig().getLong("wallrun.sprint_jump_window_ms", defaults.sprintJumpWindowMs);
        config.moveGraceMs = getConfig().getLong("wallrun.move_grace_ms", defaults.moveGraceMs);
        config.wallrunJumpCooldownMs = getConfig().getLong("wallrun.wallrun_jump_cooldown_ms", defaults.wallrunJumpCooldownMs);
        config.wallrunMaxDurationMs = getConfig().getLong("wallrun.max_duration_ms", defaults.wallrunMaxDurationMs);
        config.fallDamageGraceMs = getConfig().getLong("wallrun.fall_damage_grace_ms", defaults.fallDamageGraceMs);
        config.staminaEnabled = getConfig().getBoolean("wallrun.stamina_enabled", defaults.staminaEnabled);
        config.jumpBoostY = getConfig().getDouble("wallrun.jump_boost_y", defaults.jumpBoostY);
        config.wallrunJumpPush = getConfig().getDouble("wallrun.wallrun_jump_push", defaults.wallrunJumpPush);
        config.moveThresholdSq = getConfig().getDouble("wallrun.move_threshold_sq", defaults.moveThresholdSq);
        config.dirThresholdSq = getConfig().getDouble("wallrun.dir_threshold_sq", defaults.dirThresholdSq);
        config.forwardDotThreshold = getConfig().getDouble("wallrun.forward_dot_threshold", defaults.forwardDotThreshold);
        config.regrabRadius = getConfig().getDouble("wallrun.regrab_radius", defaults.regrabRadius);
        config.sameWallDot = getConfig().getDouble("wallrun.same_wall_dot", defaults.sameWallDot);

        wallrunSoundsEnabled = getConfig().getBoolean("sounds.enabled", true);
        wallrunStartSound = parseSound("sounds.wallrun_start.name", Sound.BLOCK_SLIME_BLOCK_STEP);
        wallrunStartVolume = (float) getConfig().getDouble("sounds.wallrun_start.volume", 0.6D);
        wallrunStartPitch = (float) getConfig().getDouble("sounds.wallrun_start.pitch", 1.2D);
        wallrunJumpSoundMain = parseSound("sounds.wallrun_jump_main.name", Sound.ENTITY_PLAYER_ATTACK_SWEEP);
        wallrunJumpVolumeMain = (float) getConfig().getDouble("sounds.wallrun_jump_main.volume", 0.7D);
        wallrunJumpPitchMain = (float) getConfig().getDouble("sounds.wallrun_jump_main.pitch", 1.3D);
        wallrunJumpSoundAccent = parseSound("sounds.wallrun_jump_accent.name", Sound.ENTITY_PLAYER_ATTACK_STRONG);
        wallrunJumpVolumeAccent = (float) getConfig().getDouble("sounds.wallrun_jump_accent.volume", 0.6D);
        wallrunJumpPitchAccent = (float) getConfig().getDouble("sounds.wallrun_jump_accent.pitch", 1.1D);

        jumpParticleCount = getConfig().getInt("particles.wallrun_jump.count", 12);
        jumpParticleType = parseParticle("particles.wallrun_jump.type", Particle.CLOUD);
        jumpParticleOffsetX = getConfig().getDouble("particles.wallrun_jump.offset_x", 0.25D);
        jumpParticleOffsetY = getConfig().getDouble("particles.wallrun_jump.offset_y", 0.1D);
        jumpParticleOffsetZ = getConfig().getDouble("particles.wallrun_jump.offset_z", 0.25D);
        jumpParticleSpeed = getConfig().getDouble("particles.wallrun_jump.speed", 0.02D);

        staminaDisplay = StaminaDisplay.from(getConfig().getString("wallrun.stamina_display", "title"));
        staminaTitleFormat = getConfig().getString("wallrun.stamina_title_format", "Stamina {bar} {percent}%");
        staminaBossbarFormat = getConfig().getString("wallrun.stamina_bossbar_format", "Stamina {percent}%");
        staminaTitleFadeIn = getConfig().getInt("wallrun.stamina_title.fade_in", 0);
        staminaTitleStay = getConfig().getInt("wallrun.stamina_title.stay", 15);
        staminaTitleFadeOut = getConfig().getInt("wallrun.stamina_title.fade_out", 5);
        staminaBarLength = getConfig().getInt("wallrun.stamina_bar.length", 20);
        staminaBarFilled = getConfig().getString("wallrun.stamina_bar.filled", "#");
        staminaBarEmpty = getConfig().getString("wallrun.stamina_bar.empty", "-");
        staminaBarOpen = getConfig().getString("wallrun.stamina_bar.open", "[");
        staminaBarClose = getConfig().getString("wallrun.stamina_bar.close", "]");
        staminaBarBold = getConfig().getBoolean("wallrun.stamina_bar.bold", true);
        staminaBarFilledColor = parseChatColor("wallrun.stamina_colors.bar_filled", ChatColor.AQUA);
        staminaBarEmptyColor = parseChatColor("wallrun.stamina_colors.bar_empty", ChatColor.DARK_GRAY);
        staminaBarFrameColor = parseChatColor("wallrun.stamina_colors.bar_frame", ChatColor.DARK_GRAY);
        staminaPercentColor = parseChatColor("wallrun.stamina_colors.percent", ChatColor.GOLD);
        staminaBossbarColorFull = parseBarColor("wallrun.stamina_bossbar.colors.full", BarColor.GREEN);
        staminaBossbarColorMid = parseBarColor("wallrun.stamina_bossbar.colors.mid", BarColor.YELLOW);
        staminaBossbarColorLow = parseBarColor("wallrun.stamina_bossbar.colors.low", BarColor.RED);
        staminaBossbarStyle = parseBarStyle("wallrun.stamina_bossbar.style", BarStyle.SOLID);

        updateCheckEnabled = getConfig().getBoolean("update_check.enabled", true);
        updateCheckNotifyOps = getConfig().getBoolean("update_check.notify_ops_on_join", true);
        updateCheckNotifyStartup = getConfig().getBoolean("update_check.notify_on_startup", true);
        updateCheckChannel = getConfig().getString("update_check.channel", "release");
        updateCheckProjectId = getConfig().getString("update_check.project_id", "jbXydfr5");
        updateCheckIntervalMs = getConfig().getLong("update_check.interval_minutes", 120L) * 60_000L;
        updateCheckTimeoutMs = getConfig().getInt("update_check.timeout_ms", 4000);
        if (updateCheckIntervalMs < 60_000L) {
            updateCheckIntervalMs = 60_000L;
        }
        if (updateCheckTimeoutMs < 1000) {
            updateCheckTimeoutMs = 1000;
        }
    }

    private boolean isSolidAt(World world, double x, double y, double z) {
        return world.getBlockAt((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z))
                .getType()
                .isSolid();
    }

    private Vec3 toVec(Location location) {
        if (location == null) {
            return new Vec3(0.0D, 0.0D, 0.0D);
        }
        return new Vec3(location.getX(), location.getY(), location.getZ());
    }

    private Vec3 toVec(Vector vector) {
        if (vector == null) {
            return new Vec3(0.0D, 0.0D, 0.0D);
        }
        return new Vec3(vector.getX(), vector.getY(), vector.getZ());
    }

    private Vector toVector(Vec3 vec) {
        return new Vector(vec.x, vec.y, vec.z);
    }

    private Vec3 toDelta(Location from, Location to) {
        if (from == null || to == null) {
            return new Vec3(0.0D, 0.0D, 0.0D);
        }
        double dx = to.getX() - from.getX();
        double dy = to.getY() - from.getY();
        double dz = to.getZ() - from.getZ();
        return new Vec3(dx, dy, dz);
    }

    private boolean isMovingForward(Vec3 moveDelta, Vec3 direction, WallrunConfig effectiveConfig) {
        Vec3 flatDirection = new Vec3(direction.x, 0.0D, direction.z);
        if (flatDirection.lengthSquared() < effectiveConfig.dirThresholdSq) {
            return false;
        }
        Vec3 move = new Vec3(moveDelta.x, 0.0D, moveDelta.z);
        if (move.lengthSquared() < effectiveConfig.moveThresholdSq) {
            return false;
        }
        flatDirection = flatDirection.normalize();
        move = move.normalize();
        return move.dot(flatDirection) > effectiveConfig.forwardDotThreshold;
    }

    private void spawnJumpParticles(Player player) {
        Location feet = player.getLocation();
        if (feet == null) {
            return;
        }
        int count = getEffectiveInt(player, "particles.wallrun_jump.count", jumpParticleCount);
        if (count <= 0) {
            return;
        }
        Particle type = getEffectiveEnum(player, "particles.wallrun_jump.type", Particle.class, jumpParticleType);
        if (type == null) {
            type = Particle.CLOUD;
        }
        double offsetX = getEffectiveDouble(player, "particles.wallrun_jump.offset_x", jumpParticleOffsetX);
        double offsetY = getEffectiveDouble(player, "particles.wallrun_jump.offset_y", jumpParticleOffsetY);
        double offsetZ = getEffectiveDouble(player, "particles.wallrun_jump.offset_z", jumpParticleOffsetZ);
        double speed = getEffectiveDouble(player, "particles.wallrun_jump.speed", jumpParticleSpeed);
        World world = player.getWorld();
        world.spawnParticle(
                type,
                feet,
                count,
                offsetX,
                offsetY,
                offsetZ,
                speed
        );
    }

    private void logBootLogo() {
        String[] logoLines = new String[] {
                "__        __      /\\       _           _           _____      _   _      _   _",
                "\\ \\      / /     /  \\     | |         | |         |  __ \\    | | | |    | \\ | |",
                " \\ \\ /\\ / /     / /\\ \\    | |         | |         | |__) |   | | | |    |  \\| |",
                "  \\ V  V /     / ____ \\   | |____     | |____     |  _  /    | |_| |    | . ` |",
                "   \\_/\\_/     /_/    \\_\\  |______|    |______|    |_|  \\_\\    \\___/     |_| \\_|"
        };
        int width = 0;
        for (String line : logoLines) {
            int len = line.length();
            while (len > 0 && line.charAt(len - 1) == ' ') {
                len--;
            }
            width = Math.max(width, len);
        }
        String[] lines = new String[logoLines.length + 2];
        System.arraycopy(logoLines, 0, lines, 0, logoLines.length);
        lines[logoLines.length] = centerLine("Smooth Parkour Action!", width);
        lines[logoLines.length + 1] = centerLine("by Selektivv", width);
        String[] colors = new String[] {
                "\u001B[91m",
                "\u001B[93m",
                "\u001B[92m",
                "\u001B[96m",
                "\u001B[94m",
                "\u001B[95m",
                "\u001B[97m"
        };
        String reset = "\u001B[0m";
        for (int i = 0; i < 3; i++) {
            getLogger().info("");
        }
        for (int i = 0; i < lines.length; i++) {
            String color = colors[i % colors.length];
            getLogger().log(Level.INFO, "{0}{1}{2}", new Object[] { color, lines[i], reset });
        }
        for (int i = 0; i < 3; i++) {
            getLogger().info("");
        }
    }

    private String centerLine(String text, int width) {
        if (text.length() >= width) {
            return text;
        }
        int left = (width - text.length()) / 2;
        int right = width - text.length() - left;
        return " ".repeat(left) + text + " ".repeat(right);
    }

    private void registerInputListener() {
        try {
            Class<? extends Event> eventClass = Class.forName("org.bukkit.event.player.PlayerInputEvent")
                    .asSubclass(Event.class);
            getServer().getPluginManager().registerEvent(
                    eventClass,
                    this,
                    EventPriority.NORMAL,
                    (listener, event) -> handleInputEvent(event),
                    this
            );
        } catch (ClassNotFoundException ignored) {
            // Bukkit/Spigot without Paper-style input events.
        }
    }

    private void handleInputEvent(Object event) {
        try {
            Object playerObj = event.getClass().getMethod("getPlayer").invoke(event);
            if (!(playerObj instanceof Player player)) {
                return;
            }
            Object inputObj = event.getClass().getMethod("getInput").invoke(event);
            if (inputObj == null) {
                return;
            }
            boolean jump = (boolean) inputObj.getClass().getMethod("isJump").invoke(inputObj);
            boolean forward = (boolean) inputObj.getClass().getMethod("isForward").invoke(inputObj);
            Boolean lastJump = lastJumpInput.get(player.getUniqueId());
            boolean jumpEdge = jump && (lastJump == null || !lastJump);
            lastJumpInput.put(player.getUniqueId(), jump);
            forwardInput.put(player.getUniqueId(), forward);
            if (!jumpEdge) {
                return;
            }
            WallrunState wallrun = states.get(player.getUniqueId());
            if (wallrun == null || !wallrun.activeWallrun) {
                return;
            }

            Location location = player.getLocation();
            if (location == null) {
                return;
            }
            Vector velocity = player.getVelocity();
            WallrunInput wallrunInput = new WallrunInput(
                    toVec(location),
                    toVec(location.getDirection()),
                    toVec(velocity),
                    new Vec3(0.0D, 0.0D, 0.0D),
                    false,
                    false,
                    false,
                    player.isOnGround(),
                    false,
                    player.isSprinting(),
                    player.isFlying(),
                    player.isGliding(),
                    player.isSwimming(),
                    player.isInsideVehicle(),
                    false
            );
            WallrunEngine activeEngine = selectEngine(player);
            Vec3 boosted = activeEngine.onWallrunJump(System.currentTimeMillis(), wallrunInput, wallrun);
            player.setVelocity(toVector(boosted));
            wallrun.activeWallrun = false;

            spawnJumpParticles(player);
            playWallrunJumpSound(player);
        } catch (ReflectiveOperationException ignored) {
        }
    }

    private void playWallrunStartSound(Player player) {
        if (!getEffectiveBoolean(player, "sounds.enabled", wallrunSoundsEnabled)) {
            return;
        }
        Location location = player.getLocation();
        if (location == null) {
            return;
        }
        Sound sound = getEffectiveEnum(player, "sounds.wallrun_start.name", Sound.class, wallrunStartSound);
        if (sound == null) {
            return;
        }
        float volume = (float) getEffectiveDouble(player, "sounds.wallrun_start.volume", wallrunStartVolume);
        float pitch = (float) getEffectiveDouble(player, "sounds.wallrun_start.pitch", wallrunStartPitch);
        player.playSound(location, sound, volume, pitch);
    }

    private void playWallrunJumpSound(Player player) {
        if (!getEffectiveBoolean(player, "sounds.enabled", wallrunSoundsEnabled)) {
            return;
        }
        Location location = player.getLocation();
        if (location == null) {
            return;
        }
        Sound mainSound = getEffectiveEnum(player, "sounds.wallrun_jump_main.name", Sound.class, wallrunJumpSoundMain);
        float mainVolume = (float) getEffectiveDouble(player, "sounds.wallrun_jump_main.volume", wallrunJumpVolumeMain);
        float mainPitch = (float) getEffectiveDouble(player, "sounds.wallrun_jump_main.pitch", wallrunJumpPitchMain);
        if (mainSound != null) {
            player.playSound(location, mainSound, mainVolume, mainPitch);
        }
        Sound accentSound = getEffectiveEnum(player, "sounds.wallrun_jump_accent.name", Sound.class, wallrunJumpSoundAccent);
        float accentVolume = (float) getEffectiveDouble(player, "sounds.wallrun_jump_accent.volume", wallrunJumpVolumeAccent);
        float accentPitch = (float) getEffectiveDouble(player, "sounds.wallrun_jump_accent.pitch", wallrunJumpPitchAccent);
        if (accentSound != null) {
            player.playSound(location, accentSound, accentVolume, accentPitch);
        }
    }

    private Sound parseSound(String path, Sound fallback) {
        String raw = getConfig().getString(path);
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return Sound.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            getLogger().log(Level.WARNING, "Unknown sound in config: {0}={1}", new Object[] { path, raw });
            return fallback;
        }
    }

    private Particle parseParticle(String path, Particle fallback) {
        String raw = getConfig().getString(path);
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return Particle.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            getLogger().log(Level.WARNING, "Unknown particle in config: {0}={1}", new Object[] { path, raw });
            return fallback;
        }
    }

    private void updateStaminaDisplay(Player player, WallrunState state) {
        if (!isStaminaEnabledFor(player) || staminaDisplayDisabled.contains(player.getUniqueId())
                || !state.activeWallrun) {
            hideStaminaDisplay(player);
            return;
        }
        StaminaDisplay display = staminaDisplay;
        Object displayOverride = getOverrideValue(player.getUniqueId(), "wallrun.stamina_display");
        if (displayOverride != null) {
            display = StaminaDisplay.from(String.valueOf(displayOverride));
        }
        if (display == StaminaDisplay.NONE) {
            hideStaminaDisplay(player);
            return;
        }
        double percent = state.staminaExhausted ? 0.0D : state.staminaRemaining;
        percent = Math.max(0.0D, Math.min(1.0D, percent));
        String titleFormat = getEffectiveString(player, "wallrun.stamina_title_format", staminaTitleFormat);
        String bossbarFormat = getEffectiveString(player, "wallrun.stamina_bossbar_format", staminaBossbarFormat);
        int fadeIn = getEffectiveInt(player, "wallrun.stamina_title.fade_in", staminaTitleFadeIn);
        int stay = getEffectiveInt(player, "wallrun.stamina_title.stay", staminaTitleStay);
        int fadeOut = getEffectiveInt(player, "wallrun.stamina_title.fade_out", staminaTitleFadeOut);
        int barLength = getEffectiveInt(player, "wallrun.stamina_bar.length", staminaBarLength);
        String barFilled = getEffectiveString(player, "wallrun.stamina_bar.filled", staminaBarFilled);
        String barEmpty = getEffectiveString(player, "wallrun.stamina_bar.empty", staminaBarEmpty);
        String barOpen = getEffectiveString(player, "wallrun.stamina_bar.open", staminaBarOpen);
        String barClose = getEffectiveString(player, "wallrun.stamina_bar.close", staminaBarClose);
        boolean barBold = getEffectiveBoolean(player, "wallrun.stamina_bar.bold", staminaBarBold);
        ChatColor filledColor = getEffectiveEnum(player, "wallrun.stamina_colors.bar_filled",
                ChatColor.class, staminaBarFilledColor);
        ChatColor emptyColor = getEffectiveEnum(player, "wallrun.stamina_colors.bar_empty",
                ChatColor.class, staminaBarEmptyColor);
        ChatColor frameColor = getEffectiveEnum(player, "wallrun.stamina_colors.bar_frame",
                ChatColor.class, staminaBarFrameColor);
        ChatColor percentColor = getEffectiveEnum(player, "wallrun.stamina_colors.percent",
                ChatColor.class, staminaPercentColor);
        BarStyle barStyle = getEffectiveEnum(player, "wallrun.stamina_bossbar.style",
                BarStyle.class, staminaBossbarStyle);
        BarColor colorFull = getEffectiveEnum(player, "wallrun.stamina_bossbar.colors.full",
                BarColor.class, staminaBossbarColorFull);
        BarColor colorMid = getEffectiveEnum(player, "wallrun.stamina_bossbar.colors.mid",
                BarColor.class, staminaBossbarColorMid);
        BarColor colorLow = getEffectiveEnum(player, "wallrun.stamina_bossbar.colors.low",
                BarColor.class, staminaBossbarColorLow);

        if (display == StaminaDisplay.TITLE) {
            String bar = buildPercentBar(percent, barLength, barFilled, barEmpty, barOpen, barClose,
                    barBold, filledColor, emptyColor, frameColor);
            String title = formatStaminaText(titleFormat, percent, bar, percentColor);
            player.sendTitle("", title, fadeIn, stay, fadeOut);
        } else if (display == StaminaDisplay.BOSSBAR) {
            BossBar bar = staminaBars.computeIfAbsent(player.getUniqueId(), id -> {
                BossBar created = getServer().createBossBar("", colorFull, barStyle);
                created.addPlayer(player);
                return created;
            });
            bar.setProgress(percent);
            bar.setTitle(formatStaminaText(bossbarFormat, percent, "", percentColor));
            bar.setStyle(barStyle);
            bar.setColor(percent > 0.6D ? colorFull : (percent > 0.3D ? colorMid : colorLow));
        }
    }

    private void hideStaminaDisplay(Player player) {
        BossBar bar = staminaBars.remove(player.getUniqueId());
        if (bar != null) {
            bar.removeAll();
        }
    }

    private String buildPercentBar(double percent,
                                   int length,
                                   String filledChar,
                                   String emptyChar,
                                   String open,
                                   String close,
                                   boolean bold,
                                   ChatColor filledColor,
                                   ChatColor emptyColor,
                                   ChatColor frameColor) {
        int safeLength = Math.max(1, length);
        int filled = (int) Math.round(percent * safeLength);
        ChatColor safeFilledColor = filledColor != null ? filledColor : ChatColor.AQUA;
        ChatColor safeEmptyColor = emptyColor != null ? emptyColor : ChatColor.DARK_GRAY;
        ChatColor safeFrameColor = frameColor != null ? frameColor : ChatColor.DARK_GRAY;
        String safeOpen = toStringValue(open, "[");
        String safeClose = toStringValue(close, "]");
        String safeFilled = toStringValue(filledChar, "#");
        String safeEmpty = toStringValue(emptyChar, "-");
        String boldCode = bold ? ChatColor.BOLD.toString() : "";
        String openPart = safeFrameColor + safeOpen + ChatColor.RESET;
        String closePart = safeFrameColor + safeClose + ChatColor.RESET;
        String filledPart = safeFilledColor + boldCode
                + safeFilled.repeat(Math.max(0, filled)) + ChatColor.RESET;
        String emptyPart = safeEmptyColor
                + safeEmpty.repeat(Math.max(0, safeLength - filled)) + ChatColor.RESET;
        return openPart + filledPart + emptyPart + closePart;
    }

    private String formatStaminaText(String format, double percent, String bar, ChatColor percentColor) {
        String safeFormat = format == null ? "" : format;
        String pct = String.valueOf(Math.round(percent * 100.0D));
        ChatColor safePercentColor = percentColor != null ? percentColor : ChatColor.GOLD;
        return safeFormat
                .replace("{percent}", safePercentColor + pct + ChatColor.RESET)
                .replace("{bar}", bar);
    }

    private BarColor parseBarColor(String path, BarColor fallback) {
        String raw = getConfig().getString(path);
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return BarColor.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            getLogger().log(Level.WARNING, "Unknown bossbar color in config: {0}={1}", new Object[] { path, raw });
            return fallback;
        }
    }

    private BarStyle parseBarStyle(String path, BarStyle fallback) {
        String raw = getConfig().getString(path);
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return BarStyle.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            getLogger().log(Level.WARNING, "Unknown bossbar style in config: {0}={1}", new Object[] { path, raw });
            return fallback;
        }
    }

    private ChatColor parseChatColor(String path, ChatColor fallback) {
        String raw = getConfig().getString(path);
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return ChatColor.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            getLogger().log(Level.WARNING, "Unknown chat color in config: {0}={1}", new Object[] { path, raw });
            return fallback;
        }
    }

    private void scheduleUpdateCheck(boolean force, Consumer<UpdateResult> callback) {
        if (!updateCheckEnabled || updateCheckProjectId == null || updateCheckProjectId.isBlank()) {
            return;
        }
        long nowMs = System.currentTimeMillis();
        UpdateResult cached = updateResult;
        if (!force && cached != null && nowMs - cached.lastCheckMs <= updateCheckIntervalMs) {
            if (callback != null) {
                callback.accept(cached);
            }
            return;
        }
        if (!updateCheckRunning.compareAndSet(false, true)) {
            if (callback != null && cached != null) {
                callback.accept(cached);
            }
            return;
        }
        getServer().getScheduler().runTaskAsynchronously(this, () -> {
            UpdateResult result = fetchUpdateResult();
            updateResult = result;
            updateCheckRunning.set(false);
            if (callback != null) {
                callback.accept(result);
            }
        });
    }

    private UpdateResult fetchUpdateResult() {
        long nowMs = System.currentTimeMillis();
        String currentVersion = getDescription().getVersion();
        String projectId = updateCheckProjectId == null ? "" : updateCheckProjectId.trim();
        if (projectId.isEmpty()) {
            return new UpdateResult(false, currentVersion, null, null, nowMs, "project_id is missing");
        }
        String channel = normalizeChannel(updateCheckChannel);
        try {
            URI uri = buildModrinthUri(projectId);
            HttpClient client = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofMillis(updateCheckTimeoutMs))
                    .build();
            HttpRequest request = HttpRequest.newBuilder(uri)
                    .timeout(Duration.ofMillis(updateCheckTimeoutMs))
                    .header("User-Agent", "Wallrun/" + currentVersion + " (modrinth update check)")
                    .GET()
                    .build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                return new UpdateResult(false, currentVersion, null, null, nowMs,
                        "HTTP " + response.statusCode());
            }
            ModrinthVersion[] versions = GSON.fromJson(response.body(), ModrinthVersion[].class);
            if (versions == null || versions.length == 0) {
                return new UpdateResult(false, currentVersion, null, null, nowMs, "no versions returned");
            }
            ModrinthVersion latest = null;
            for (ModrinthVersion version : versions) {
                if (version == null || version.version_number == null || version.version_type == null
                        || version.date_published == null) {
                    continue;
                }
                if (!version.version_type.equalsIgnoreCase(channel)) {
                    continue;
                }
                if (latest == null || version.date_published.compareTo(latest.date_published) > 0) {
                    latest = version;
                }
            }
            if (latest == null) {
                return new UpdateResult(false, currentVersion, null, null, nowMs,
                        "no versions match channel " + channel);
            }
            String latestVersion = latest.version_number;
            String latestUrl = extractPrimaryUrl(latest);
            boolean updateAvailable = latestVersion != null && !latestVersion.equalsIgnoreCase(currentVersion);
            return new UpdateResult(updateAvailable, currentVersion, latestVersion, latestUrl, nowMs, null);
        } catch (JsonSyntaxException ex) {
            return new UpdateResult(false, currentVersion, null, null, nowMs, "invalid response");
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return new UpdateResult(false, currentVersion, null, null, nowMs, ex.getMessage());
        } catch (IOException | IllegalArgumentException ex) {
            return new UpdateResult(false, currentVersion, null, null, nowMs, ex.getMessage());
        }
    }

    private URI buildModrinthUri(String projectId) {
        String loadersJson = GSON.toJson(MODRINTH_LOADERS);
        String encodedLoaders = URLEncoder.encode(loadersJson, StandardCharsets.UTF_8);
        String url = "https://api.modrinth.com/v2/project/" + projectId + "/version?loaders=" + encodedLoaders;
        return URI.create(url);
    }

    private String normalizeChannel(String raw) {
        if (raw == null) {
            return "release";
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        return switch (normalized) {
            case "alpha", "beta", "release" -> normalized;
            default -> "release";
        };
    }

    private String extractPrimaryUrl(ModrinthVersion version) {
        if (version.files == null || version.files.isEmpty()) {
            return null;
        }
        for (ModrinthFile file : version.files) {
            if (file != null && file.primary && file.url != null) {
                return file.url;
            }
        }
        for (ModrinthFile file : version.files) {
            if (file != null && file.url != null) {
                return file.url;
            }
        }
        return null;
    }

    private void sendUpdateMessage(Player player, UpdateResult result) {
        String latest = result.latestVersion == null ? "unknown" : result.latestVersion;
        player.sendMessage(ChatColor.GOLD + "[Wallrun] Update available: " + ChatColor.YELLOW + latest
                + ChatColor.GRAY + " (current " + result.currentVersion + ")");
        if (result.latestUrl != null && !result.latestUrl.isBlank()) {
            player.sendMessage(ChatColor.GRAY + result.latestUrl);
        }
    }

    private String joinArgs(String[] args, int startIndex) {
        if (startIndex >= args.length) {
            return "";
        }
        StringBuilder builder = new StringBuilder(args[startIndex]);
        for (int i = startIndex + 1; i < args.length; i++) {
            builder.append(' ').append(args[i]);
        }
        return builder.toString();
    }

    private static final class UpdateResult {
        private final boolean updateAvailable;
        private final String currentVersion;
        private final String latestVersion;
        private final String latestUrl;
        private final long lastCheckMs;
        private final String error;

        private UpdateResult(boolean updateAvailable,
                             String currentVersion,
                             String latestVersion,
                             String latestUrl,
                             long lastCheckMs,
                             String error) {
            this.updateAvailable = updateAvailable;
            this.currentVersion = currentVersion;
            this.latestVersion = latestVersion;
            this.latestUrl = latestUrl;
            this.lastCheckMs = lastCheckMs;
            this.error = error;
        }
    }

    private static final class ModrinthVersion {
        private String version_number;
        private String version_type;
        private String date_published;
        private List<ModrinthFile> files;
    }

    private static final class ModrinthFile {
        private String url;
        private boolean primary;
    }

    private enum SetupPage {
        INTRO,
        CORE,
        TIMING,
        STAMINA,
        JUMP,
        EFFECTS,
        UPDATE,
        PRESETS,
        FINISH
    }

    private enum SetupValueType {
        BOOLEAN,
        DOUBLE,
        INT,
        LONG,
        ENUM
    }

    private static final class SetupSetting {
        private final String key;
        private final String label;
        private final SetupValueType type;
        private final String description;
        private final double min;
        private final double max;
        private final double step;
        private final List<String> enumValues;

        private SetupSetting(String key, String label, SetupValueType type, String description,
                             double min, double max, double step, List<String> enumValues) {
            this.key = key;
            this.label = label;
            this.type = type;
            this.description = description;
            this.min = min;
            this.max = max;
            this.step = step;
            this.enumValues = enumValues == null ? Collections.emptyList() : enumValues;
        }

        private static SetupSetting slider(String key, String label, String description,
                                           double min, double max, double step) {
            return new SetupSetting(key, label, SetupValueType.DOUBLE, description, min, max, step, null);
        }

        private static SetupSetting sliderInt(String key, String label, String description,
                                              int min, int max, int step) {
            return new SetupSetting(key, label, SetupValueType.INT, description, min, max, step, null);
        }

        private static SetupSetting sliderLong(String key, String label, String description,
                                               long min, long max, long step) {
            return new SetupSetting(key, label, SetupValueType.LONG, description, min, max, step, null);
        }

        private static SetupSetting toggle(String key, String label, String description) {
            return new SetupSetting(key, label, SetupValueType.BOOLEAN, description, 0.0D, 1.0D, 1.0D, null);
        }

        private static SetupSetting enumSetting(String key, String label, String description, List<String> values) {
            return new SetupSetting(key, label, SetupValueType.ENUM, description, 0.0D, 0.0D, 0.0D, values);
        }
    }

    private static final class SetupSession {
        private final SetupPage page;
        private final Map<Integer, SetupSetting> slotMap;

        private SetupSession(SetupPage page, Map<Integer, SetupSetting> slotMap) {
            this.page = page;
            this.slotMap = slotMap;
        }
    }

    private static final class SetupHolder implements InventoryHolder {
        private final SetupPage page;
        private Inventory inventory;

        private SetupHolder(SetupPage page) {
            this.page = page;
        }

        private void setInventory(Inventory inventory) {
            this.inventory = inventory;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private enum GuiType {
        MAIN,
        ADMIN_MAIN,
        PLAYER_SELECT,
        CONFIG
    }

    private enum ConfigScope {
        SELF,
        GLOBAL,
        PLAYER
    }

    private enum PendingType {
        CONFIG_VALUE,
        PLAYER_SELECT
    }

    private static final class GuiHolder implements InventoryHolder {
        private final GuiType type;
        private final int page;
        private final ConfigScope scope;
        private final UUID targetId;
        private final String targetName;
        private Inventory inventory;

        private GuiHolder(GuiType type, int page, ConfigScope scope, UUID targetId, String targetName) {
            this.type = type;
            this.page = page;
            this.scope = scope;
            this.targetId = targetId;
            this.targetName = targetName;
        }

        private void setInventory(Inventory inventory) {
            this.inventory = inventory;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private static final class PendingInput {
        private final PendingType type;
        private final ConfigScope scope;
        private final UUID targetId;
        private final String targetName;
        private final ConfigEntry entry;
        private final int page;

        private PendingInput(PendingType type, ConfigScope scope, UUID targetId,
                             String targetName, ConfigEntry entry, int page) {
            this.type = type;
            this.scope = scope;
            this.targetId = targetId;
            this.targetName = targetName;
            this.entry = entry;
            this.page = page;
        }

        private static PendingInput configValue(ConfigScope scope, UUID targetId,
                                                String targetName, ConfigEntry entry, int page) {
            return new PendingInput(PendingType.CONFIG_VALUE, scope, targetId, targetName, entry, page);
        }

        private static PendingInput playerSelect() {
            return new PendingInput(PendingType.PLAYER_SELECT, null, null, null, null, 0);
        }
    }

    private enum ValueType {
        BOOLEAN,
        INT,
        LONG,
        DOUBLE,
        STRING,
        STAMINA_DISPLAY,
        CHAT_COLOR,
        SOUND,
        PARTICLE,
        BAR_COLOR,
        BAR_STYLE
    }

    private enum ConfigEntry {
        WALLRUN_SPEED("wallrun.speed", ValueType.DOUBLE),
        WALLRUN_PUSH("wallrun.push", ValueType.DOUBLE),
        WALL_CHECK_DISTANCE("wallrun.wall_check_distance", ValueType.DOUBLE),
        MOVE_THRESHOLD_SQ("wallrun.move_threshold_sq", ValueType.DOUBLE),
        DIR_THRESHOLD_SQ("wallrun.dir_threshold_sq", ValueType.DOUBLE),
        FORWARD_DOT_THRESHOLD("wallrun.forward_dot_threshold", ValueType.DOUBLE),
        SPRINT_JUMP_WINDOW_MS("wallrun.sprint_jump_window_ms", ValueType.LONG),
        MOVE_GRACE_MS("wallrun.move_grace_ms", ValueType.LONG),
        WALLRUN_JUMP_COOLDOWN_MS("wallrun.wallrun_jump_cooldown_ms", ValueType.LONG),
        MAX_DURATION_MS("wallrun.max_duration_ms", ValueType.LONG),
        FALL_DAMAGE_GRACE_MS("wallrun.fall_damage_grace_ms", ValueType.LONG),
        STAMINA_ENABLED("wallrun.stamina_enabled", ValueType.BOOLEAN),
        STAMINA_DISPLAY("wallrun.stamina_display", ValueType.STAMINA_DISPLAY),
        STAMINA_TITLE_FORMAT("wallrun.stamina_title_format", ValueType.STRING),
        STAMINA_BOSSBAR_FORMAT("wallrun.stamina_bossbar_format", ValueType.STRING),
        STAMINA_TITLE_FADE_IN("wallrun.stamina_title.fade_in", ValueType.INT),
        STAMINA_TITLE_STAY("wallrun.stamina_title.stay", ValueType.INT),
        STAMINA_TITLE_FADE_OUT("wallrun.stamina_title.fade_out", ValueType.INT),
        STAMINA_BAR_LENGTH("wallrun.stamina_bar.length", ValueType.INT),
        STAMINA_BAR_FILLED("wallrun.stamina_bar.filled", ValueType.STRING),
        STAMINA_BAR_EMPTY("wallrun.stamina_bar.empty", ValueType.STRING),
        STAMINA_BAR_OPEN("wallrun.stamina_bar.open", ValueType.STRING),
        STAMINA_BAR_CLOSE("wallrun.stamina_bar.close", ValueType.STRING),
        STAMINA_BAR_BOLD("wallrun.stamina_bar.bold", ValueType.BOOLEAN),
        STAMINA_COLOR_BAR_FILLED("wallrun.stamina_colors.bar_filled", ValueType.CHAT_COLOR),
        STAMINA_COLOR_BAR_EMPTY("wallrun.stamina_colors.bar_empty", ValueType.CHAT_COLOR),
        STAMINA_COLOR_BAR_FRAME("wallrun.stamina_colors.bar_frame", ValueType.CHAT_COLOR),
        STAMINA_COLOR_PERCENT("wallrun.stamina_colors.percent", ValueType.CHAT_COLOR),
        STAMINA_BOSSBAR_STYLE("wallrun.stamina_bossbar.style", ValueType.BAR_STYLE),
        STAMINA_BOSSBAR_COLOR_FULL("wallrun.stamina_bossbar.colors.full", ValueType.BAR_COLOR),
        STAMINA_BOSSBAR_COLOR_MID("wallrun.stamina_bossbar.colors.mid", ValueType.BAR_COLOR),
        STAMINA_BOSSBAR_COLOR_LOW("wallrun.stamina_bossbar.colors.low", ValueType.BAR_COLOR),
        JUMP_BOOST_Y("wallrun.jump_boost_y", ValueType.DOUBLE),
        WALLRUN_JUMP_PUSH("wallrun.wallrun_jump_push", ValueType.DOUBLE),
        REGRAB_RADIUS("wallrun.regrab_radius", ValueType.DOUBLE),
        SAME_WALL_DOT("wallrun.same_wall_dot", ValueType.DOUBLE),
        SOUNDS_ENABLED("sounds.enabled", ValueType.BOOLEAN),
        WALLRUN_START_SOUND_NAME("sounds.wallrun_start.name", ValueType.SOUND),
        WALLRUN_START_SOUND_VOLUME("sounds.wallrun_start.volume", ValueType.DOUBLE),
        WALLRUN_START_SOUND_PITCH("sounds.wallrun_start.pitch", ValueType.DOUBLE),
        WALLRUN_JUMP_MAIN_SOUND_NAME("sounds.wallrun_jump_main.name", ValueType.SOUND),
        WALLRUN_JUMP_MAIN_SOUND_VOLUME("sounds.wallrun_jump_main.volume", ValueType.DOUBLE),
        WALLRUN_JUMP_MAIN_SOUND_PITCH("sounds.wallrun_jump_main.pitch", ValueType.DOUBLE),
        WALLRUN_JUMP_ACCENT_SOUND_NAME("sounds.wallrun_jump_accent.name", ValueType.SOUND),
        WALLRUN_JUMP_ACCENT_SOUND_VOLUME("sounds.wallrun_jump_accent.volume", ValueType.DOUBLE),
        WALLRUN_JUMP_ACCENT_SOUND_PITCH("sounds.wallrun_jump_accent.pitch", ValueType.DOUBLE),
        WALLRUN_JUMP_PARTICLE_TYPE("particles.wallrun_jump.type", ValueType.PARTICLE),
        WALLRUN_JUMP_PARTICLE_COUNT("particles.wallrun_jump.count", ValueType.INT),
        WALLRUN_JUMP_PARTICLE_OFFSET_X("particles.wallrun_jump.offset_x", ValueType.DOUBLE),
        WALLRUN_JUMP_PARTICLE_OFFSET_Y("particles.wallrun_jump.offset_y", ValueType.DOUBLE),
        WALLRUN_JUMP_PARTICLE_OFFSET_Z("particles.wallrun_jump.offset_z", ValueType.DOUBLE),
        WALLRUN_JUMP_PARTICLE_SPEED("particles.wallrun_jump.speed", ValueType.DOUBLE),
        UPDATE_CHECK_ENABLED("update_check.enabled", ValueType.BOOLEAN),
        UPDATE_CHECK_NOTIFY_OPS("update_check.notify_ops_on_join", ValueType.BOOLEAN),
        UPDATE_CHECK_NOTIFY_STARTUP("update_check.notify_on_startup", ValueType.BOOLEAN),
        UPDATE_CHECK_CHANNEL("update_check.channel", ValueType.STRING),
        UPDATE_CHECK_PROJECT_ID("update_check.project_id", ValueType.STRING),
        UPDATE_CHECK_INTERVAL_MINUTES("update_check.interval_minutes", ValueType.LONG),
        UPDATE_CHECK_TIMEOUT_MS("update_check.timeout_ms", ValueType.INT);

        private final String key;
        private final ValueType type;

        ConfigEntry(String key, ValueType type) {
            this.key = key;
            this.type = type;
        }

        Object parseValue(String raw) {
            String trimmed = raw == null ? "" : raw.trim();
            return switch (type) {
                case BOOLEAN -> parseBoolean(trimmed);
                case INT -> parseInt(trimmed);
                case LONG -> parseLong(trimmed);
                case DOUBLE -> parseDouble(trimmed);
                case STRING -> trimmed;
                case STAMINA_DISPLAY -> parseStaminaDisplay(trimmed);
                case CHAT_COLOR -> parseEnumName(trimmed, ChatColor.class);
                case SOUND -> parseEnumName(trimmed, Sound.class);
                case PARTICLE -> parseEnumName(trimmed, Particle.class);
                case BAR_COLOR -> parseEnumName(trimmed, BarColor.class);
                case BAR_STYLE -> parseEnumName(trimmed, BarStyle.class);
            };
        }

        List<String> suggestValues() {
            return switch (type) {
                case BOOLEAN -> List.of("true", "false");
                case STAMINA_DISPLAY -> List.of("title", "bossbar", "none");
                case CHAT_COLOR -> enumNames(ChatColor.class);
                case SOUND -> enumNames(Sound.class);
                case PARTICLE -> enumNames(Particle.class);
                case BAR_COLOR -> enumNames(BarColor.class);
                case BAR_STYLE -> enumNames(BarStyle.class);
                default -> Collections.emptyList();
            };
        }

        static ConfigEntry byKey(String key) {
            if (key == null) {
                return null;
            }
            for (ConfigEntry entry : values()) {
                if (entry.key.equalsIgnoreCase(key)) {
                    return entry;
                }
            }
            return null;
        }

        static List<String> keys() {
            return Arrays.stream(values())
                    .map(entry -> entry.key)
                    .toList();
        }

        private static Boolean parseBoolean(String raw) {
            if (raw.equalsIgnoreCase("true") || raw.equalsIgnoreCase("on") || raw.equalsIgnoreCase("yes")) {
                return true;
            }
            if (raw.equalsIgnoreCase("false") || raw.equalsIgnoreCase("off") || raw.equalsIgnoreCase("no")) {
                return false;
            }
            return null;
        }

        private static Integer parseInt(String raw) {
            try {
                return Integer.valueOf(raw);
            } catch (NumberFormatException ex) {
                return null;
            }
        }

        private static Long parseLong(String raw) {
            try {
                return Long.valueOf(raw);
            } catch (NumberFormatException ex) {
                return null;
            }
        }

        private static Double parseDouble(String raw) {
            try {
                return Double.valueOf(raw);
            } catch (NumberFormatException ex) {
                return null;
            }
        }

        private static String parseStaminaDisplay(String raw) {
            if (raw.isBlank()) {
                return null;
            }
            String normalized = raw.trim().toLowerCase(Locale.ROOT);
            if (normalized.equals("title") || normalized.equals("bossbar") || normalized.equals("boss_bar")
                    || normalized.equals("boss") || normalized.equals("none") || normalized.equals("off")
                    || normalized.equals("disabled")) {
                return normalized.replace("boss_bar", "bossbar");
            }
            return null;
        }

        private static String parseEnumName(String raw, Class<?> enumType) {
            if (raw.isBlank()) {
                return null;
            }
            String upper = raw.trim().toUpperCase(Locale.ROOT);
            if (!enumType.isEnum()) {
                if (OldEnum.class.isAssignableFrom(enumType)) {
                    try {
                        Object value = enumType.getMethod("valueOf", String.class).invoke(null, upper);
                        if (value instanceof OldEnum<?> oldEnum) {
                            return oldEnum.name();
                        }
                    } catch (ReflectiveOperationException ignored) {
                    }
                }
                return null;
            }
            for (Object constant : enumType.getEnumConstants()) {
                String name = ((Enum<?>) constant).name();
                if (name.equalsIgnoreCase(upper)) {
                    return name;
                }
            }
            return null;
        }

        private static List<String> enumNames(Class<?> enumType) {
            if (!enumType.isEnum()) {
                if (OldEnum.class.isAssignableFrom(enumType)) {
                    try {
                        Object values = enumType.getMethod("values").invoke(null);
                        if (values instanceof Object[] array) {
                            return Arrays.stream(array)
                                    .filter(Objects::nonNull)
                                    .map(value -> {
                                        if (value instanceof OldEnum<?> oldEnum) {
                                            return oldEnum.name();
                                        }
                                        return String.valueOf(value);
                                    })
                                    .toList();
                        }
                    } catch (ReflectiveOperationException ignored) {
                    }
                }
                return Collections.emptyList();
            }
            return Arrays.stream(enumType.getEnumConstants())
                    .map(constant -> ((Enum<?>) constant).name())
                    .toList();
        }
    }

    private enum StaminaDisplay {
        TITLE,
        BOSSBAR,
        NONE;

        static StaminaDisplay from(String raw) {
            if (raw == null) {
                return TITLE;
            }
            String normalized = raw.trim().toLowerCase(Locale.ROOT);
            return switch (normalized) {
                case "bossbar", "boss_bar", "boss" -> BOSSBAR;
                case "none", "off", "disabled" -> NONE;
                default -> TITLE;
            };
        }
    }
}
