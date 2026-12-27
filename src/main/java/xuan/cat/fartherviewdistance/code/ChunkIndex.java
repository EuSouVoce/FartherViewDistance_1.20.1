package xuan.cat.fartherviewdistance.code;

import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import xuan.cat.fartherviewdistance.api.branch.BranchMinecraft;
import xuan.cat.fartherviewdistance.api.branch.BranchPacket;
import xuan.cat.fartherviewdistance.code.branch.MinecraftCode;
import xuan.cat.fartherviewdistance.code.branch.PacketCode;
import xuan.cat.fartherviewdistance.code.command.Command;
import xuan.cat.fartherviewdistance.code.data.ConfigData;
import xuan.cat.fartherviewdistance.code.data.viewmap.ViewShape;
import xuan.cat.fartherviewdistance.code.metrics.MetricsCollector;

import java.util.Set;

public final class ChunkIndex extends JavaPlugin {

    private static Plugin plugin;
    private static ChunkServer chunkServer;
    private static ConfigData configData;
    private static BranchPacket branchPacket;
    private static BranchMinecraft branchMinecraft;
    private static final Set<String> SUPPORTED = Set.of("26.4", "26.4.1");
    private static boolean folia;

    @Override
    public void onEnable() {
        // protocolManager = ProtocolLibrary.getProtocolManager();
        ChunkIndex.plugin = this;

        this.saveDefaultConfig();
        ChunkIndex.configData = new ConfigData(this, this.getConfig());

        final String bukkitVersion = Bukkit.getBukkitVersion();
        final String minecraftVersion = Bukkit.getMinecraftVersion();

        // Check whether FartherViewDistance is compatible with the installed server version
        if (ChunkIndex.SUPPORTED.contains(minecraftVersion)) {
            // https://docs.papermc.io/paper/dev/folia-support/#checking-for-folia
            try {
                Class.forName("io.papermc.paper.threadedregions.RegionizedServer");
                ChunkIndex.folia = true;
            }
            catch (ClassNotFoundException _) {
                ChunkIndex.folia = false;
            }

            ChunkIndex.branchPacket = new PacketCode();
            ChunkIndex.branchMinecraft = new MinecraftCode();
            ChunkIndex.chunkServer = new ChunkServer(ChunkIndex.configData, this, ViewShape.ROUND,
                    ChunkIndex.branchMinecraft, ChunkIndex.branchPacket, ChunkIndex.folia);

        } else {
            getLogger().warning("Unsupported Version, for versions < 1.21.4 downgrade to 9.9.2, for versions > 1.21.4 download the corresponding version");
            getServer().getPluginManager().disablePlugin(this);
            throw new IllegalArgumentException("Unsupported MC version: " + minecraftVersion + " Bukkit Version:" + bukkitVersion);
        }

        // Initialize for already online players
        for (final Player player : Bukkit.getOnlinePlayers())
            ChunkIndex.chunkServer.initView(player);
        for (final World world : Bukkit.getWorlds())
            ChunkIndex.chunkServer.initWorld(world);

        // Register bukkit listener and PlaceholderAPI expansion
        Bukkit.getPluginManager().registerEvents(new ChunkEvent(ChunkIndex.chunkServer, ChunkIndex.branchPacket, ChunkIndex.branchMinecraft), this);
        try {
            if (Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null) {
                Class.forName("me.clip.placeholderapi.expansion.PlaceholderExpansion");
                ChunkPlaceholder.registerPlaceholder();
                getLogger().info("PlaceholderAPI detected. Placeholders working!");
            }
        } catch (NoClassDefFoundError | ClassNotFoundException e) {
            getLogger().warning("PlaceholderAPI not found. Placeholders will not be available!");
        }

        // Register /viewdistance command
        this.getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, commands -> {
            commands.registrar().register(Command.bootstrap());
        });

        // bStats
        final int pluginId = 26238;
        final Metrics metrics = new Metrics(this, pluginId, folia);
        try {
            // Access the private 'metricsBase' field on Metrics
            final java.lang.reflect.Field baseField = metrics.getClass().getDeclaredField("metricsBase");
            baseField.setAccessible(true);
            final Object metricsBase = baseField.get(metrics);
            // Access the private 'enabled' field on MetricsBase subclass
            final java.lang.reflect.Field enabledField = metricsBase.getClass().getDeclaredField("enabled");
            enabledField.setAccessible(true);
            final boolean enabled = enabledField.getBoolean(metricsBase);
            if (enabled) {
                // Initialize the metrics collector and set up custom charts only if metrics are
                // enabled
                MetricsCollector.initialize(this);
                this.setupCustomMetrics(metrics);
            }
        } catch (final Exception e) {
            /* Do nothing if it fails */
        }
    }

    /**
     * Set up custom metrics charts for bStats
     * 
     * @param metrics The bStats metrics instance
     */
    private void setupCustomMetrics(final Metrics metrics) {
        // View distance metrics
        metrics.addCustomChart(new Metrics.SingleLineChart("average_view_distance",
                MetricsCollector::getAverageViewDistance));

        // Network speed metrics
        metrics.addCustomChart(new Metrics.SingleLineChart("average_network_speed_kbps",
                () -> MetricsCollector.getAverageNetworkSpeed() / 1024));

        // Load metrics - fast
        metrics.addCustomChart(new Metrics.SingleLineChart("load_fast_5s",
                MetricsCollector::getLoadFast5s));

        metrics.addCustomChart(new Metrics.SingleLineChart("load_fast_1m",
                MetricsCollector::getLoadFast1m));

        metrics.addCustomChart(new Metrics.SingleLineChart("load_fast_5m",
                MetricsCollector::getLoadFast5m));

        // Load metrics - slow
        metrics.addCustomChart(new Metrics.SingleLineChart("load_slow_5s",
                MetricsCollector::getLoadSlow5s));

        metrics.addCustomChart(new Metrics.SingleLineChart("load_slow_1m",
                MetricsCollector::getLoadSlow1m));

        metrics.addCustomChart(new Metrics.SingleLineChart("load_slow_5m",
                MetricsCollector::getLoadSlow5m));

        // Consumption metrics
        metrics.addCustomChart(new Metrics.SingleLineChart("consumption_5s",
                MetricsCollector::getConsume5s));

        metrics.addCustomChart(new Metrics.SingleLineChart("consumption_1m",
                MetricsCollector::getConsume1m));

        metrics.addCustomChart(new Metrics.SingleLineChart("consumption_5m",
                MetricsCollector::getConsume5m));

        // Distribution charts
        metrics.addCustomChart(new Metrics.DrilldownPie("network_speed_distribution",
                MetricsCollector::getNetworkSpeedDistribution));

        metrics.addCustomChart(new Metrics.DrilldownPie("view_distance_distribution",
                MetricsCollector::getViewDistanceDistribution));
    }

    @Override
    public void onDisable() {
        if (Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null) {
            ChunkPlaceholder.unregisterPlaceholder();
        }
        if (ChunkIndex.chunkServer != null)
            ChunkIndex.chunkServer.close();
    }

    public ChunkIndex() {
        super();
    }

    public static ChunkServer getChunkServer() {
        return ChunkIndex.chunkServer;
    }

    public static ConfigData getConfigData() {
        return ChunkIndex.configData;
    }

    public static Plugin getPlugin() {
        return ChunkIndex.plugin;
    }

}
