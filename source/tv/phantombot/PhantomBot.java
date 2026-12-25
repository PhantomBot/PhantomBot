/*
 * Copyright (C) 2016-2026 phantombot.github.io/PhantomBot
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package tv.phantombot;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.security.SecureRandom;
import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import org.apache.commons.io.FileUtils;
import org.apache.commons.io.filefilter.WildcardFileFilter;
import org.apache.commons.lang3.SystemUtils;
import org.json.JSONException;

import com.gmt2001.PathValidator;
import com.gmt2001.TwitchAPIv5;
import com.gmt2001.datastore.DataStore;
import com.gmt2001.datastore.SqliteStore;
import com.gmt2001.datastore2.Datastore2;
import com.gmt2001.httpclient.HttpClient;
import com.gmt2001.httpclient.URIUtil;
import com.gmt2001.httpwsserver.HTTPWSServer;
import com.gmt2001.httpwsserver.auth.WsSharedRWTokenAuthenticationHandler;
import com.gmt2001.ratelimiters.ExponentialBackoff;
import com.gmt2001.twitch.TwitchAuthorizationCodeFlow;
import com.gmt2001.twitch.TwitchClientCredentialsFlow;
import com.gmt2001.twitch.cache.ViewerCache;
import com.gmt2001.twitch.eventsub.EventSub;
import com.gmt2001.twitch.tmi.TwitchMessageInterface;
import com.gmt2001.util.Reflect;
import com.gmt2001.util.RestartRunner;
import com.gmt2001.util.concurrent.ExecutorService;
import com.illusionaryone.GitHubAPIv3;
import com.illusionaryone.StreamLabsAPI;
import com.illusionaryone.YouTubeAPIv3;
import com.mcawful.PanelPasskeyHandler;
import com.mcawful.social.SocialPlatformRegistry;
import com.mcawful.social.SocialPoller;

import io.netty.util.internal.logging.InternalLoggerFactory;
import io.netty.util.internal.logging.JdkLoggerFactory;
import net.engio.mbassy.listener.Handler;
import reactor.util.Loggers;
import tv.phantombot.CaselessProperties.Transaction;
import tv.phantombot.cache.DonationsCache;
import tv.phantombot.cache.EmotesCache;
import tv.phantombot.cache.FollowersCache;
import tv.phantombot.cache.StreamElementsCache;
import tv.phantombot.cache.TipeeeStreamCache;
import tv.phantombot.cache.TwitchCache;
import tv.phantombot.cache.TwitchTeamsCache;
import tv.phantombot.cache.UsernameCache;
import tv.phantombot.cache.ViewerListCache;
import tv.phantombot.console.ConsoleEventHandler;
import tv.phantombot.console.ConsoleInputListener;
import tv.phantombot.discord.DiscordAPI;
import tv.phantombot.event.EventBus;
import tv.phantombot.event.Listener;
import tv.phantombot.event.command.CommandEvent;
import tv.phantombot.event.irc.complete.IrcJoinCompleteEvent;
import tv.phantombot.event.jvm.PropertiesLoadedEvent;
import tv.phantombot.event.jvm.PropertiesReloadedEvent;
import tv.phantombot.event.jvm.ShutdownEvent;
import tv.phantombot.httpserver.HTTPAuthenticatedHandler;
import tv.phantombot.httpserver.HTTPNoAuthHandler;
import tv.phantombot.httpserver.HTTPOAuthHandler;
import tv.phantombot.httpserver.HTTPPanelAndYTHandler;
import tv.phantombot.httpserver.HttpSetupHandler;
import tv.phantombot.panel.PanelUser.PanelUser;
import tv.phantombot.panel.PanelUser.PanelUserHandler;
import tv.phantombot.panel.WsAlertsPollsHandler;
import tv.phantombot.panel.WsPanelHandler;
import tv.phantombot.panel.WsPanelRemoteLoginHandler;
import tv.phantombot.script.RhinoRuntime;
import tv.phantombot.script.Script;
import tv.phantombot.script.ScriptEventManager;
import tv.phantombot.script.ScriptFileWatcher;
import tv.phantombot.script.ScriptManager;
import tv.phantombot.twitch.api.Helix;
import tv.phantombot.twitch.api.TwitchValidate;
import tv.phantombot.twitch.irc.TwitchSession;
import tv.phantombot.ytplayer.WsYTHandler;

public final class PhantomBot implements Listener {

    /* Bot Information */
    private TwitchAuthorizationCodeFlow authflow;
    private TwitchClientCredentialsFlow appflow;

    /* Caches */
    private FollowersCache followersCache;
    private EmotesCache emotesCache;
    private TwitchCache twitchCache;
    private TwitchTeamsCache twitchTeamCache;
    private TipeeeStreamCache tipeeeStreamCache;
    private ViewerListCache viewerListCache;
    private StreamElementsCache streamElementCache;
    private SocialPoller socialPoller;
    public static boolean twitchCacheReady = false;

    /* Sockets */
    private WsAlertsPollsHandler alertsPollsHandler;
    private WsPanelHandler panelHandler;
    private WsYTHandler ytHandler;
    private HTTPOAuthHandler oauthHandler;
    private HTTPAuthenticatedHandler httpAuthenticatedHandler;
    private HTTPPanelAndYTHandler httpPanelHandler;
    private HttpSetupHandler httpSetupHandler;

    /* PhantomBot Information */
    private static PhantomBot instance;
    private static boolean reloadScripts = false;
    private static boolean silentScriptsLoad = false;
    private static boolean enableDebugging = false;
    private static boolean enableDebuggingLogOnly = false;
    private static boolean enableRhinoDebugger = false;
    private static boolean isInExitState = false;
    private boolean isExiting = false;

    /* Other Information */
    private TwitchSession session;
    private SecureRandom random;
    private boolean joined = false;
    private TwitchMessageInterface tmi;

    // Error codes
    // [...] by convention, a nonzero status code indicates abnormal termination. (see System.exit() JavaDoc)
    private static final int EXIT_STATUS_OK = 0;
    private static final int EXIT_STATUS_ERROR = 1;

    private ExponentialBackoff initChatBackoff = new ExponentialBackoff(5000L, 60000L);

    /**
     * PhantomBot Instance.
     *
     * @return PhantomBot The current instance of PhantomBot
     */
    public static PhantomBot instance() {
        return instance;
    }

    /**
     * Current Repo Of PhantomBot.
     *
     * @return String The current GitHub repository version of PhantomBot.
     */
    public String repoVersion() {
        return RepoVersion.getRepoVersion();
    }

    /**
     * Current Version Of PhantomBot.
     *
     * @return String Display version of PhantomBot.
     */
    public String botVersion() {
        return "PhantomBot Version: " + RepoVersion.getPhantomBotVersion() + " (" + RepoVersion.getBuildType() + (RepoVersion.isDocker() ? ", Docker" : "") + ")";
    }

    /**
     * Used by the panel on the informations tab.
     *
     * @return String PhantomBot information for the Panel.
     */
    public String getBotInfo() {
        return botVersion() + " (Revision: " + this.repoVersion() + ")";
    }

    /**
     * Current Build Revision
     *
     * @return String The build revision of PhantomBot.
     */
    public String botRevision() {
        return "Build Revision: " + this.repoVersion();
    }

    /**
     * Only used on bot boot up for now.
     *
     * @return bot creator
     */
    public String getBotCreator() {
        return "Creator: mast3rplan";
    }

    /**
     * Only used on bot boot up for now.
     *
     * @return bot developers
     */
    public String botDevelopers() {
        return "Developers: gmt2001, Kojitsari, ScaniaTV, & IllusionaryOne";
    }

    /**
     * Only used on bot boot up for now.
     *
     * @return bot website
     */
    public String getWebSite() {
        return "https://phantombot.dev/";
    }

    /**
     * Prints a message in the bot console.
     *
     * @param message
     */
    private void print(String message) {
        com.gmt2001.Console.out.println(message);
    }

    /**
     * Check to see if YouTube Key is configured.
     *
     * @return
     */
    public boolean isYouTubeKeyEmpty() {
        return CaselessProperties.instance().getProperty("youtubekey", "").isEmpty();
    }

    public static void setLevel(java.util.logging.Level targetLevel) {
        java.util.logging.Logger root = java.util.logging.Logger.getLogger("");
        root.setLevel(targetLevel);
        for (java.util.logging.Handler handler : root.getHandlers()) {
            handler.setLevel(targetLevel);
        }
        System.out.println("level set: " + targetLevel.getName());
    }

    /**
     * Constructor for PhantomBot object.
     *
     */
    @SuppressWarnings({"removal"})
    public PhantomBot() {
        PhantomBot.enableDebugging = CaselessProperties.instance().getPropertyAsBoolean("debugon", false);

        /* Set the exeption handler */
        com.gmt2001.Console.debug.println("Set uncaught exception handler");
        Thread.setDefaultUncaughtExceptionHandler(com.gmt2001.UncaughtExceptionHandler.instance());

        com.gmt2001.Console.debug.println("Disable netty resolver warnings");
        java.util.logging.Logger l = java.util.logging.Logger.getLogger("io.netty.resolver.dns.DefaultDnsServerAddressStreamProvider");
        l.setLevel(java.util.logging.Level.OFF);

        /**
         * @botproperty reactordebug - If `true`, internal debugging for Reactor HTTP and WS processing is sent to the console. Default `false`
         * @botpropertycatsort reactordebug 300 900 Debug
         * @botpropertyrestart reactordebug
         */
        if (CaselessProperties.instance().getPropertyAsBoolean("reactordebug", false)) {
            com.gmt2001.Console.debug.println("Enable reactor debug");
            Loggers.useVerboseConsoleLoggers();
        }

        /**
         * @botproperty internaldebug - If `true`, internal debugging from JDK and other libraries are sent to the console. Default `false`
         * @botpropertycatsort internaldebug 500 900 Debug
         * @botpropertyrestart internaldebug
         */
        if (CaselessProperties.instance().getPropertyAsBoolean("internaldebug", false)) {
            com.gmt2001.Console.debug.println("Enable JDK debug");
            setLevel(java.util.logging.Level.ALL);
            InternalLoggerFactory.setDefaultFactory(JdkLoggerFactory.INSTANCE);
        }

        /* Start loading the bot information */
        this.print("");
        this.print(this.botVersion());
        this.print(this.botRevision());
        this.print(this.getBotCreator());
        this.print(this.botDevelopers());
        this.print(this.getWebSite());
        this.print("");
        if (RepoVersion.isStressTest()) {
            this.print("----------------");
            this.print("Stress Test Mode");
            this.print("----------------");
            this.print("");
        }

        try {
            Files.deleteIfExists(Paths.get("./logs/.placeholder"));
        } catch (IOException ex) {}

        com.gmt2001.Console.debug.println("Check and refresh User tokens");
        this.authflow = new TwitchAuthorizationCodeFlow(CaselessProperties.instance().getProperty("clientid"), CaselessProperties.instance().getProperty("clientsecret"));
        boolean authflowrefreshed = this.authflow.checkAndRefreshTokens();
        com.gmt2001.Console.debug.println("Check and refresh App token");
        this.appflow = new TwitchClientCredentialsFlow(CaselessProperties.instance().getProperty("clientid"), CaselessProperties.instance().getProperty("clientsecret"));
        this.appflow.checkAndRefreshToken(true);
        if (authflowrefreshed) {
            com.gmt2001.Console.debug.println("Reload configuration");
            ConfigurationManager.getConfiguration();
        }

        /* twitch cache */
        PhantomBot.twitchCacheReady = false;

        /* Load up a new SecureRandom for the scripts to use */
        this.random = new SecureRandom();

        if (CaselessProperties.instance().getProperty("datastore", "NONESTORE").equals("NONESTORE")
            && SqliteStore.hasDatabase(CaselessProperties.instance().getProperty("datastoreconfig", ""))
            && SqliteStore.isAvailable(CaselessProperties.instance().getProperty("datastoreconfig", ""))
            && SqliteStore.instance().GetFileList().length > 0) {
                com.gmt2001.Console.debug.println("Switch to SQLiteStore2");
            Transaction t = CaselessProperties.instance().startTransaction(CaselessProperties.Transaction.PRIORITY_MAX);
            t.setProperty("datastore", "SQLiteStore2");
            t.commit();
        }

        /* Load the datastore */
        com.gmt2001.Console.debug.println("Init Datastore2");
        Datastore2.init();

        /* Set the oauth key in the Twitch api and perform a validation. */
        com.gmt2001.Console.debug.println("Validate OAuths");
        this.validateOAuth();

        /* Check if the OS is Linux. */
        if (SystemUtils.IS_OS_LINUX && System.getProperty("interactive") == null) {
            try {
                com.gmt2001.Console.debug.println("Write PID");
                long pid = Reflect.pid();

                Files.write(Paths.get(Reflect.GetExecutionPath(), "PhantomBot." + this.getBotName() + ".pid"), Long.toString(pid).getBytes(StandardCharsets.UTF_8), StandardOpenOption.CREATE,
                        StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING);
            } catch (IOException | NumberFormatException ex) {
                com.gmt2001.Console.err.printStackTrace(ex);
            }
        }

        /* Start things and start loading the scripts. */
        com.gmt2001.Console.debug.println("Schedule init");
        ExecutorService.schedule(this::init, 250, TimeUnit.MILLISECONDS);
    }

    public void validateOAuth() {
        if (!CaselessProperties.instance().getProperty("apioauth", "").isEmpty()) {
            com.gmt2001.Console.debug.println("Validate API OAuth");
            Helix.instance().setOAuth(CaselessProperties.instance().getProperty("apioauth", ""));
            TwitchValidate.instance().validateAPI(CaselessProperties.instance().getProperty("apioauth", ""), "API (apioauth)");
        }

        if (!CaselessProperties.instance().getProperty("oauth", "").isEmpty()) {
            /* Validate the chat OAUTH token. */
            com.gmt2001.Console.debug.println("Validate Chat OAuth");
            TwitchValidate.instance().validateChat(CaselessProperties.instance().getProperty("oauth"), "CHAT (oauth)");

            TwitchValidate.instance().checkOAuthInconsistencies(this.getChannelName());
        }

        if (!CaselessProperties.instance().getProperty("appoauth", "").isEmpty()) {
            /* Validate the chat OAUTH token. */
            com.gmt2001.Console.debug.println("Validate App OAuth");
            TwitchValidate.instance().validateApp(CaselessProperties.instance().getProperty("appoauth"), "APP (appoauth)");
        }
    }

    private void initChat() {
        if (CaselessProperties.instance().getProperty("channel", "").isBlank()) {
            com.gmt2001.Console.debug.println("Channel not set");
            if (ConfigurationManager.newSetup()) {
                if (!ConfigurationManager.setupStarted()) {
                    com.gmt2001.Console.warn.println();
                    com.gmt2001.Console.warn.println("Detected new installation, starting setup process...");
                    com.gmt2001.Console.warn.println();
                    ConfigurationManager.doSetup();
                }
            }
            com.gmt2001.Console.warn.println();
            com.gmt2001.Console.warn.println("Channel to join is not set");
            com.gmt2001.Console.warn
                    .println("Please go the the bots built-in setup page and set the Channel in the Admin section");
            com.gmt2001.Console.warn.println("The default URL is http://localhost:"
                    + CaselessProperties.instance().getPropertyAsInt("baseport", 25000) + "/setup/");
            com.gmt2001.Console.warn.println();
            com.gmt2001.Console.warn.println("The current panel username is: "
                    + CaselessProperties.instance().getProperty("paneluser", "panel"));
            com.gmt2001.Console.warn.println(PanelUserHandler.getConfigPasswordLine());
            com.gmt2001.Console.warn.println();
            if (!this.initChatBackoff.GetIsBackingOff()) {
                com.gmt2001.Console.warn
                        .println("Will check again in " + (this.initChatBackoff.GetNextInterval() / 1000) + " seconds");
                com.gmt2001.Console.warn.println();
                this.initChatBackoff.BackoffAsync(() -> {
                    this.initChat();
                });
            }
        } else if (!TwitchValidate.instance().isChatValid()) {
            com.gmt2001.Console.debug.println("Bot OAuth not set");
            com.gmt2001.Console.warn.println();
            com.gmt2001.Console.warn.println("The Bot (Chat) OAuth is not set or is invalid");
            com.gmt2001.Console.warn
                    .println("Please go the the bots built-in oauth page and setup a new Bot (Chat) token");
            com.gmt2001.Console.warn.println("The default URL is http://localhost:"
                    + CaselessProperties.instance().getPropertyAsInt("baseport", 25000) + "/oauth/");
            com.gmt2001.Console.warn.println();
            com.gmt2001.Console.warn.println("The current panel username is: "
                    + CaselessProperties.instance().getProperty("paneluser", "panel"));
            com.gmt2001.Console.warn.println(PanelUserHandler.getConfigPasswordLine());
            com.gmt2001.Console.warn.println();
            if (!this.initChatBackoff.GetIsBackingOff()) {
                com.gmt2001.Console.warn
                        .println("Will check again in " + (this.initChatBackoff.GetNextInterval() / 1000) + " seconds");
                com.gmt2001.Console.warn.println();
                this.initChatBackoff.BackoffAsync(() -> {
                    this.initChat();
                });
            }
        } else if (!TwitchValidate.instance().isAPIValid()) {
            com.gmt2001.Console.debug.println("API OAuth not set");
            com.gmt2001.Console.warn.println();
            com.gmt2001.Console.warn.println("The Broadcaster (API) OAuth is not set or is invalid");
            com.gmt2001.Console.warn
                    .println("Please go the the bots built-in oauth page and setup a new Broadcaster (API) token");
            com.gmt2001.Console.warn.println("The default URL is http://localhost:"
                    + CaselessProperties.instance().getPropertyAsInt("baseport", 25000) + "/oauth/");
            com.gmt2001.Console.warn.println();
            com.gmt2001.Console.warn.println("The current panel username is: "
                    + CaselessProperties.instance().getProperty("paneluser", "panel"));
            com.gmt2001.Console.warn.println(PanelUserHandler.getConfigPasswordLine());
            com.gmt2001.Console.warn.println();
            if (!this.initChatBackoff.GetIsBackingOff()) {
                com.gmt2001.Console.warn
                        .println("Will check again in " + (this.initChatBackoff.GetNextInterval() / 1000) + " seconds");
                com.gmt2001.Console.warn.println();
                this.initChatBackoff.BackoffAsync(() -> {
                    this.initChat();
                });
            }
        } else if (this.session == null) {
            this.initAPIsWebConfigs();
            this.initScripts();
            /* Start a session instance and then connect to WS-IRC @ Twitch. */
            com.gmt2001.Console.debug.println("Init Session");
            this.session = new TwitchSession(this.getChannelName(), this.getBotName());
            this.session.doSubscribe();

            com.gmt2001.Console.debug.println("Init TMI");
            this.tmi = new TwitchMessageInterface();
        }
    }

    /**
     * Tells you if the build is a nightly.
     *
     * @return
     */
    public boolean isNightly() {
        return RepoVersion.isNightlyBuild();
    }

    /**
     * Tells you if the build is a pre-release.
     * @deprecated This build type is not used
     */
    @Deprecated(since = "3.8.0.0", forRemoval = true)
    public boolean isPrerelease() {
        return RepoVersion.isPrereleaseBuild();
    }

    public TwitchAuthorizationCodeFlow getAuthFlow() {
        return this.authflow;
    }

    public TwitchClientCredentialsFlow getAppFlow() {
        return this.appflow;
    }

    public void reconnect() {
        if (this.session != null) {
            com.gmt2001.Console.debug.println("Reconnect session");
            this.session.reconnect();
        }

        if (this.tmi != null) {
            com.gmt2001.Console.debug.println("Reconnect TMI");
            this.tmi.reconnect();
        }

        com.gmt2001.Console.debug.println("Reconnect EventSub");
        EventSub.instance().reconnect();
    }

    public void reloadProperties() {
        com.gmt2001.Console.debug.println("Check Panel Login");
        this.checkPanelLogin();
        PanelUser.reloadConfigUsers();

        if (CaselessProperties.instance().getPropertyAsBoolean("webenable", true)) {
            PanelPasskeyHandler.printStartupSetupLink(false);
        }

        com.gmt2001.Console.debug.println("Set OAuth");
        Helix.instance().setOAuth(CaselessProperties.instance().getProperty("apioauth", ""));

        if (this.httpAuthenticatedHandler != null) {
            com.gmt2001.Console.debug.println("Update Authenticated handler");
            this.httpAuthenticatedHandler.updateAuth(CaselessProperties.instance().getProperty("webauth"), this.getPanelOAuth().replace("oauth:", ""));
        }

        if (this.panelHandler != null) {
            com.gmt2001.Console.debug.println("Update Panel websocket handler");
            ((WsSharedRWTokenAuthenticationHandler) this.panelHandler.getAuthHandler()).setReadWriteToken(CaselessProperties.instance().getProperty("webauth"));
        }

        if (this.alertsPollsHandler != null) {
            com.gmt2001.Console.debug.println("Update Alerts and Polls websocket handler");
            ((WsSharedRWTokenAuthenticationHandler) this.alertsPollsHandler.getAuthHandler()).setReadWriteToken(CaselessProperties.instance().getProperty("webauth"));
        }

        if (this.oauthHandler != null) {
            com.gmt2001.Console.debug.println("Update OAuth handler");
            this.oauthHandler.updateAuth();
        }

        if (this.httpPanelHandler != null) {
            com.gmt2001.Console.debug.println("Update Panel handler");
            this.httpPanelHandler.updateAuth();
        }

        if (this.httpSetupHandler != null) {
            com.gmt2001.Console.debug.println("Update Setup handler");
            this.httpSetupHandler.updateAuth();
        }

        com.gmt2001.Console.debug.println("Post PropertiesReloaded");
        EventBus.instance().postAsync(new PropertiesReloadedEvent());
    }

    /**
     * Enables or disables the debug mode.
     *
     * @param debug
     */
    public static void setDebugging(boolean debug) {
        if (debug) {
            com.gmt2001.Console.out.println("Debug Mode Enabled");
        }

        PhantomBot.enableDebugging = debug;
    }

    /**
     * Enables or disables log only debug mode.
     *
     * @param debug
     */
    public static void setDebuggingLogOnly(boolean debug) {
        if (debug) {
            com.gmt2001.Console.out.println("Debug Log Only Mode Enabled");
        }

        PhantomBot.enableDebugging = debug;
        PhantomBot.enableDebuggingLogOnly = debug;
    }

    /**
     * Tells you the bot name.
     *
     * @return bot name
     */
    public String getBotName() {
        return TwitchValidate.instance().getChatLogin();
    }

    public HTTPPanelAndYTHandler getHTTPPanelAndYTHandler() {
        return this.httpPanelHandler;
    }

    public HTTPOAuthHandler getHTTPOAuthHandler() {
        return this.oauthHandler;
    }

    public HttpSetupHandler getHTTPSetupHandler() {
        return this.httpSetupHandler;
    }

    /**
     * Gives you the current data store
     *
     * @return this.dataStore
     */
    public DataStore getDataStore() {
        return DataStore.instance();
    }

    /**
     * Tells you if the bot is exiting
     *
     * @return exit
     */
    public boolean isExiting() {
        return this.isExiting;
    }

    /**
     * Gives you the channel for that channelName.
     *
     * @return
     */
    public String getChannelName() {
        /**
         * @botproperty channel - The Twitch channel the bot will operate in
         * @botpropertycatsort channel 30 10 Admin
         * @botpropertyrestart channel
         */
        return CaselessProperties.instance().getProperty("channel", "").toLowerCase();
    }

    /**
     * Tells you if the discord token has been set.
     *
     * @return
     */
    public boolean hasDiscordToken() {
        return !CaselessProperties.instance().getProperty("discord_token", "").isEmpty();
    }

    /**
     * Gives you the session for that channel.
     *
     * @return
     */
    public TwitchSession getSession() {
        return this.session;
    }

    /**
     * @return The {@link TwitchMessageInterface} for the IRC connection
     */
    public TwitchMessageInterface getTMI() {
        return this.tmi;
    }

    /**
     * Helper method to see if a module is enabled.
     *
     * @param module Module name to check for
     * @return boolean If the module is enabled or not
     */
    public boolean checkModuleEnabled(String module) {
        try {
            return this.getDataStore().GetString("modules", "", module).equals("true");
        } catch (NullPointerException ex) {
            return false;
        }
    }

    public String getDataStoreType() {
        return CaselessProperties.instance().getProperty("datastore", "H2Store2");
    }

    /**
     * Checks if a value is true in the datastore.
     *
     * @param table Db table to check.
     * @param key Db key to check in that table.
     * @return
     */
    public boolean checkDataStore(String table, String key) {
        try {
            return (this.getDataStore().HasKey(table, "", key) && this.getDataStore().GetString(table, "", key).equals("true"));
        } catch (NullPointerException ex) {
            return false;
        }
    }

    /**
     * Method that returns the basic bot info.
     *
     * @return
     */
    public String getBotInformation() {
        return "\r\nJava Version: " + System.getProperty("java.runtime.version") + "\r\nOS Version: " + System.getProperty("os.name") + " "
                + System.getProperty("os.version") + " (" + System.getProperty("os.arch") + ")\r\n" + this.getBotInfo() + "\r\n\r\n";
    }

    /**
     * Method that gets the PhantomBot properties.
     *
     * @return
     * @deprecated Please use {@link CaselessProperties#instance()} instead
     */
    @Deprecated(since = "3.6.4.0", forRemoval = true)
    public CaselessProperties getProperties() {
        return CaselessProperties.instance();
    }

    private void checkPanelLogin() {
        /**
         * @botproperty paneluser - The username to login to the panel. Default `panel`
         * @botpropertycatsort paneluser 20 40 Panel Login
         */
        /**
         * @botproperty panelpassword - The password to login to the panel. Default is a randomly generated password
         * @botpropertycatsort panelpassword 30 40 Panel Login
         */
        /**
         * @botproperty panelpasswordless - If `true`, the panel login (and its _RO and _YT logins) can only sign in with a passkey and panelpassword is not accepted anywhere. Turned on, and panelpassword removed, when the panel login adds a passkey with a setup link. Only turn it on where passkeys work (HTTPS with a trusted certificate, or http://localhost). While it has no passkey, a one-time setup link is printed in the console at startup. Default `false`
         * @botpropertycatsort panelpasswordless 35 40 Panel Login
         */
        if (CaselessProperties.instance().getProperty("paneluser", "").contains(":")) {
            com.gmt2001.Console.debug.println("Fix colon");
            Transaction t = CaselessProperties.instance().startTransaction();
            t.setProperty("paneluser", CaselessProperties.instance().getProperty("paneluser", "").replace(":", ""));
            t.commit();
            com.gmt2001.Console.warn.println("");
            com.gmt2001.Console.warn.println("Found a colon in panel username...");
            com.gmt2001.Console.warn.println("The panel username has been changed to: " + CaselessProperties.instance().getProperty("paneluser", "panel"));
            com.gmt2001.Console.warn.println("");
        }
        if (!PanelUserHandler.isConfigPasswordless() && CaselessProperties.instance().getProperty("panelpassword", "").isBlank()) {
            com.gmt2001.Console.debug.println("Generate password");
            String pass = PhantomBot.generateRandomString(12);
            Transaction t = CaselessProperties.instance().startTransaction();
            t.setProperty("panelpassword", pass);
            t.commit();
            com.gmt2001.Console.out.println("");
            com.gmt2001.Console.out.println("Did not find a panel password...");
            com.gmt2001.Console.out.println("The panel username has been set to: " + CaselessProperties.instance().getProperty("paneluser", "panel"));
            com.gmt2001.Console.out.println("The panel password has been set to: " + pass);
            com.gmt2001.Console.out.println("You can change this on the setup page of the bots webserver");
            com.gmt2001.Console.out.println("The default URL is http://localhost:" + CaselessProperties.instance().getPropertyAsInt("baseport", 25000) + "/setup/");
            com.gmt2001.Console.out.println("");
            PanelPasskeyHandler.printStartupSetupLink(true);
        }
    }

    private String getPanelOAuth() {
        String pass = CaselessProperties.instance().getProperty("oauth", (String) null);
        if (pass == null) {
            pass = PhantomBot.generateRandomString(12);
        }

        return pass;
    }

    private void initWeb() {
        /* Is the web toggle enabled? */
        /**
         * @botproperty webenable - If `true`, the bots webserver is started. Default `true`
         * @botpropertycatsort webenable 300 700 HTTP/WS
         * @botpropertyrestart webenable
         */
        if (CaselessProperties.instance().getPropertyAsBoolean("webenable", true)) {
            com.gmt2001.Console.debug.println("Check Panel Login");
            this.checkPanelLogin();
            PanelPasskeyHandler.printStartupSetupLink(false);
            com.gmt2001.Console.debug.println("Init Web Server");
            HTTPWSServer.instance();
            com.gmt2001.Console.debug.println("Register NoAuth handler");
            new HTTPNoAuthHandler().register();
            com.gmt2001.Console.debug.println("Register Setup handler");
            this.httpSetupHandler = new HttpSetupHandler();
            this.httpSetupHandler.register();
            com.gmt2001.Console.debug.println("Register Authenticated handler");
            this.httpAuthenticatedHandler = new HTTPAuthenticatedHandler(CaselessProperties.instance().getProperty("webauth"), this.getPanelOAuth().replace("oauth:", ""));
            this.httpAuthenticatedHandler.register();
            com.gmt2001.Console.debug.println("Register Panel handler");
            this.httpPanelHandler = new HTTPPanelAndYTHandler();
            this.httpPanelHandler.register();
            com.gmt2001.Console.debug.println("Register OAuth handler");
            this.oauthHandler = new HTTPOAuthHandler();
            this.oauthHandler.register();
            com.gmt2001.Console.debug.println("Register WS Panel handler");
            this.panelHandler = (WsPanelHandler) new WsPanelHandler(CaselessProperties.instance().getProperty("webauthro"), CaselessProperties.instance().getProperty("webauth")).register();
            com.gmt2001.Console.debug.println("Register WS Remote handler");
            new WsPanelRemoteLoginHandler().register();
            com.gmt2001.Console.debug.println("Register RestartRunner");
            RestartRunner.instance().register();
        }
    }

    private void initConsoleEventBus() {
        /* check if the console is interactive */
        if (System.getProperty("interactive") != null) {
            com.gmt2001.Console.debug.println("Init input listener");
            ConsoleInputListener consoleIL = new ConsoleInputListener();
            /* Start the Console Input Listener */
            consoleIL.start();
        }

        /* Register PhantomBot (this) with the event bus. */
        com.gmt2001.Console.debug.println("Register PhantomBot EventBus");
        EventBus.instance().register(this);
        /* Register the script manager with the event bus. */
        com.gmt2001.Console.debug.println("Register ScriptEventManager EventBus");
        EventBus.instance().register(ScriptEventManager.instance());
        /* Register the console event handler */
        com.gmt2001.Console.debug.println("Register ConsoleEventHandler EventBus");
        EventBus.instance().register(ConsoleEventHandler.instance());
    }

    private void initAPIsWebConfigs() {
        if (!TwitchValidate.instance().isChatValid()) {
            com.gmt2001.Console.debug.println("Bot OAuth not set");
            return;
        }

        com.gmt2001.Console.debug.println("Register Alerts handler");
        this.alertsPollsHandler = (WsAlertsPollsHandler) new WsAlertsPollsHandler(CaselessProperties.instance().getProperty("webauthro"),
                CaselessProperties.instance().getProperty("webauth")).register();

        /* Is the music toggled on? */
        /**
         * @botproperty musicenable - If `true`, enables the websocket handler for the Song Request/YouTube player. Default `true`
         * @botpropertycatsort musicenable 500 50 Misc
         * @botpropertyrestart musicenable
         */
        if (CaselessProperties.instance().getPropertyAsBoolean("musicenable", true)) {
            com.gmt2001.Console.debug.println("Register YT handler");
            this.ytHandler = (WsYTHandler) new WsYTHandler(CaselessProperties.instance().getProperty("ytauthro"), CaselessProperties.instance().getProperty("ytauth")).register();
        }
        /* Connect to Discord if the data is present. */
        /**
         * @botproperty discord_token - The Bot token from the Discord Developer portal
         * @botpropertycatsort discord_token 10 200 Discord
         * @botpropertyrestart discord_token
         */
        if (!CaselessProperties.instance().getProperty("discord_token", "").isEmpty()) {
            com.gmt2001.Console.debug.println("Init Discord");
            DiscordAPI.instance().connect(CaselessProperties.instance().getProperty("discord_token", ""));
        }

        /* Set the YouTube API Key if provided. */
        /**
         * @botproperty youtubekey - The access token for YouTube APIv3
         * @botpropertycatsort youtubekey 10 230 YouTube
         * @botpropertyrestart youtubekey
         */
        if (!CaselessProperties.instance().getProperty("youtubekey", "").isEmpty()) {
            com.gmt2001.Console.debug.println("Init YT API");
            YouTubeAPIv3.instance().SetAPIKey(CaselessProperties.instance().getProperty("youtubekey", ""));
        }

        /* print a extra line in the console. */
        this.print("");

        /* Create configuration for YTPlayer v2.0 for the WS port. */
        String data = "";
        String http = (CaselessProperties.instance().getPropertyAsBoolean("usehttps", true) ? "https://" : "http://");

        try {
            com.gmt2001.Console.debug.println("Generate YT Player Config");
            data += "// Configuration for YTPlayer\r\n";
            data += "// Automatically Generated by PhantomBot at Startup\r\n";
            data += "// Do NOT Modify! Overwritten when PhantomBot is restarted!\r\n";
            data += "var playerPort = " + CaselessProperties.instance().getPropertyAsInt("baseport", 25000) + ";\r\n";
            data += "var channelName = \"" + this.getChannelName() + "\";\r\n";
            data += "var auth=\"" + CaselessProperties.instance().getProperty("ytauth") + "\";\r\n";
            data += "var http=\"" + http + "\";\r\n";
            data += "function getPlayerPort() { return playerPort; }\r\n";
            data += "function getChannelName() { return channelName; }\r\n";
            data += "function getAuth() { return auth; }\r\n";
            data += "function getProtocol() { return http; }\r\n";

            /* Create a new file if it does not exist */
            Files.createDirectories(PathValidator.getRealPath(Paths.get("./web/ytplayer/js/")));

            /* Write the data to that file */
            Files.write(Paths.get("./web/ytplayer/js/playerConfig.js"), data.getBytes(StandardCharsets.UTF_8), StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING);
        } catch (IOException ex) {
            com.gmt2001.Console.err.printStackTrace(ex);
        }

        /* Create configuration for YTPlayer Playlist v2.0 for the WS port. */
        data = "";
        try {
            com.gmt2001.Console.debug.println("Generate YT Playlist Config");
            data += "//Configuration for YTPlayer\r\n";
            data += "//Automatically Generated by PhantomBot at Startup\r\n";
            data += "//Do NOT Modify! Overwritten when PhantomBot is restarted!\r\n";
            data += "var playerPort = " + CaselessProperties.instance().getPropertyAsInt("baseport", 25000) + ";\r\n";
            data += "var channelName = \"" + this.getChannelName() + "\";\r\n";
            data += "var auth=\"" + CaselessProperties.instance().getProperty("ytauthro") + "\";\r\n";
            data += "var http=\"" + http + "\";\r\n";
            data += "function getPlayerPort() { return playerPort; }\r\n";
            data += "function getChannelName() { return channelName; }\r\n";
            data += "function getAuth() { return auth; }\r\n";
            data += "function getProtocol() { return http; }\r\n";

            /* Create a new file if it does not exist */
            Files.createDirectories(PathValidator.getRealPath(Paths.get("./web/playlist/js/")));

            /* Write the data to that file */
            Files.write(Paths.get("./web/playlist/js/playerConfig.js"), data.getBytes(StandardCharsets.UTF_8), StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING);
        } catch (IOException ex) {
            com.gmt2001.Console.err.printStackTrace(ex);
        }

        /* Create configuration for Read-Only Access to WS port. */
        data = "";
        try {
            com.gmt2001.Console.debug.println("Generate Panel Config");
            data += "// Configuration for Control Panel\r\n";
            data += "// Automatically Generated by PhantomBot at Startup\r\n";
            data += "// Do NOT Modify! Overwritten when PhantomBot is restarted!\r\n";
            data += "var panelSettings = {\r\n";
            data += "    panelPort   : " + CaselessProperties.instance().getPropertyAsInt("baseport", 25000) + ",\r\n";
            data += "    channelName : \"" + this.getChannelName() + "\",\r\n";
            data += "    auth        : \"" + CaselessProperties.instance().getProperty("webauthro") + "\",\r\n";
            data += "    http        : \"" + http + "\"\r\n";
            data += "};\r\n\r\n";
            data += "function getPanelPort() { return panelSettings.panelPort; }\r\n";
            data += "function getChannelName() { return panelSettings.channelName; }\r\n";
            data += "function getAuth() { return panelSettings.auth; }\r\n";
            data += "function getProtocol() { return panelSettings.http; }\r\n";

            /* Create a new file if it does not exist */
            Files.createDirectories(PathValidator.getRealPath(Paths.get("./web/common/js/")));

            /* Write the data to that file */
            Files.write(Paths.get("./web/common/js/wsConfig.js"), data.getBytes(StandardCharsets.UTF_8), StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING);
        } catch (IOException ex) {
            com.gmt2001.Console.err.printStackTrace(ex);
        }
    }

    @SuppressWarnings({"removal"})
    private void initScripts() {
        if (!TwitchValidate.instance().isChatValid()) {
            com.gmt2001.Console.debug.println("Bot OAuth not set");
            return;
        }
        /* Export all these to the $. api in the scripts. */
        /**
         * @botproperty owner - The name of the bot owner, who has administrator privileges to the bot
         * @botpropertycatsort owner 40 10 Admin
         * @botpropertyrestart owner
         */
        com.gmt2001.Console.debug.println("Init globals");
        RhinoRuntime.ExposePropertyToScripts("inidb", DataStore.instance());
        RhinoRuntime.ExposePropertyToScripts("datastore", Datastore2.instance());
        RhinoRuntime.ExposePropertyToScripts("username", UsernameCache.instance());
        RhinoRuntime.ExposePropertyToScripts("twitch", TwitchAPIv5.instance());
        RhinoRuntime.ExposePropertyToScripts("helix", Helix.instance());
        RhinoRuntime.ExposePropertyToScripts("botName", this.getBotName());
        RhinoRuntime.ExposePropertyToScripts("channelName", this.getChannelName());
        RhinoRuntime.ExposePropertyToScripts("ownerName", CaselessProperties.instance().getProperty("owner", this.getChannelName()).toLowerCase());
        RhinoRuntime.ExposePropertyToScripts("ytplayer", this.ytHandler);
        RhinoRuntime.ExposePropertyToScripts("panelsocketserver", this.panelHandler);
        RhinoRuntime.ExposePropertyToScripts("alertspollssocket", this.alertsPollsHandler);
        RhinoRuntime.ExposePropertyToScripts("random", this.random);
        RhinoRuntime.ExposePropertyToScripts("youtube", YouTubeAPIv3.instance());
        RhinoRuntime.ExposePropertyToScripts("twitchCacheReady", PhantomBot.twitchCacheReady);
        RhinoRuntime.ExposePropertyToScripts("isNightly", this.isNightly());
        RhinoRuntime.ExposePropertyToScripts("isPrerelease", this.isPrerelease());
        RhinoRuntime.ExposePropertyToScripts("version", this.botVersion());
        RhinoRuntime.ExposePropertyToScripts("changed", CaselessProperties.instance().getPropertyAsBoolean("newSetup", false));
        RhinoRuntime.ExposePropertyToScripts("discordAPI", DiscordAPI.instance());
        RhinoRuntime.ExposePropertyToScripts("hasDiscordToken", hasDiscordToken());
        RhinoRuntime.ExposePropertyToScripts("streamLabsAPI", StreamLabsAPI.instance());
        this.twitchCache = TwitchCache.instance();
        RhinoRuntime.ExposePropertyToScripts("twitchcache", this.twitchCache);
        RhinoRuntime.ExposePropertyToScripts("viewer", ViewerCache.instance());
        RhinoRuntime.ExposePropertyToScripts("socialPlatforms", SocialPlatformRegistry.instance());

        /* And finally try to load init, that will then load the scripts */
        try {
            RhinoRuntime.init(getEnableRhinoDebugger());
            com.gmt2001.Console.debug.println("Load init.js");
            ScriptManager.loadScript(new File("./scripts/init.js"), "init.js");
        } catch (IOException ex) {
            com.gmt2001.Console.err.printStackTrace(ex);
        }
    }

    private void init() {
        /* open a new thread for when the bot is exiting */
        com.gmt2001.Console.debug.println("Set exit handler");
        Thread thread = new Thread(() -> {
            this.onExit();
        }, "tv.phantombot.PhantomBot::onExit");

        /* Get the un time for that new thread we just created */
        Runtime.getRuntime().addShutdownHook(thread);

        /* Check for a update with PhantomBot */
        com.gmt2001.Console.debug.println("Check update");
        this.doCheckPhantomBotUpdate();

        /* Perform SQLite datbase backups. */
        /**
         * @botproperty backupdbauto - If `true`, the database is backed up to the ./backups folder every so often. Default is based on preference of the driver. SQLiteStore2 and H2Store2 defeault to `true`
         * @botpropertycatsort backupdbauto 400 30 Datastore
         *
         */
        if (CaselessProperties.instance().getPropertyAsBoolean("backupdbauto", CaselessProperties.instance().getPropertyAsBoolean("backupsqliteauto", Datastore2.instance().defaultBackupPreference()))) {
            com.gmt2001.Console.debug.println("Backup on boot");
            this.doBackupDB();
        }

        this.initConsoleEventBus();
        this.initWeb();
        this.initChat();
    }

    /**
     * Used for exiting the bot
     *
     */
    @SuppressWarnings("SleepWhileInLoop")
    public void onExit() {
        this.print(this.getBotName() + " is shutting down...");

        this.print("Sending the shutdown event to scripts...");
        com.gmt2001.Console.debug.println("Send Shutdown event");
        EventBus.instance().post(new ShutdownEvent());

        this.isExiting = true;
        PhantomBot.isInExitState = true;

        this.print("Stopping all events and message dispatching...");
        com.gmt2001.Console.debug.println("Kill file watcher and event manager");
        try {
            ScriptFileWatcher.instance().kill();
        } catch (IOException e) {
            com.gmt2001.Console.err.printStackTrace(e);
        }
        ScriptEventManager.instance().kill();

        /* Gonna need a way to pass this to all channels */
        if (this.getSession() != null) {
            com.gmt2001.Console.debug.println("Close session");
            this.getSession().close();
        } else if (this.tmi != null) {
            com.gmt2001.Console.debug.println("Close TMI");
            this.tmi.shutdown();
        }

        com.gmt2001.Console.debug.println("Shutdown EventSub");
        EventSub.instance().shutdown();

        /* Shutdown all caches */
        if (this.twitchCache != null) {
            this.print("Terminating the Twitch status cache...");
            com.gmt2001.Console.debug.println("Kill TwitchCache");
            TwitchCache.instance().kill();
        }

        if (this.twitchTeamCache != null) {
            this.print("Terminating the Twitch Team cache...");
            com.gmt2001.Console.debug.println("Kill TwitchTeamsCache");
            this.twitchTeamCache.kill();
        }

        if (this.followersCache != null) {
            this.print("Terminating the Twitch channel follower cache...");
            com.gmt2001.Console.debug.println("Kill FollowersCache");
            FollowersCache.instance().kill();
        }

        this.print("Terminating the Streamlabs cache...");
        com.gmt2001.Console.debug.println("Kill DonationsCache");
        DonationsCache.instance().kill();

        if (this.tipeeeStreamCache != null) {
            this.print("Terminating the TipeeeStream cache...");
            com.gmt2001.Console.debug.println("Kill TipeeeStreamCache");
            TipeeeStreamCache.instance().kill();
        }

        if (this.streamElementCache != null) {
            this.print("Terminating the StreamElementsCache cache...");
            com.gmt2001.Console.debug.println("Kill StreamElementsCache");
            StreamElementsCache.instance().kill();
        }

        if (this.socialPoller != null) {
            this.print("Terminating the social media poller...");
            com.gmt2001.Console.debug.println("Kill SocialPoller");
            this.socialPoller.kill();
        }

        SocialPlatformRegistry.instance().shutdown();

        this.print("Terminating all script modules...");
        com.gmt2001.Console.debug.println("Kill scripts");
        Map<String, Script> scripts = ScriptManager.getScripts();
        scripts.entrySet().forEach((script) -> {
            script.getValue().kill();
        });

        /* Check to see if web is enabled */
        if (CaselessProperties.instance().getPropertyAsBoolean("webenable", true)) {
            this.print("Shutting down all web socket/http servers...");
            com.gmt2001.Console.debug.println("Shutdown HTTP server");
            HTTPWSServer.instance().close();
        }

        try {
            for (int i = 5; i > 0; i--) {
                com.gmt2001.Console.out.print("\rWaiting for everything else to shutdown... " + i + " ");
                Thread.sleep(1000);
            }
        } catch (InterruptedException ex) {
            com.gmt2001.Console.out.print("\r\n");
            com.gmt2001.Console.err.printStackTrace(ex);
        }

        com.gmt2001.Console.out.print("\r\n");
        this.print("Closing the database...");
        com.gmt2001.Console.debug.println("Close DB");
        Datastore2.instance().dispose();

        com.gmt2001.Console.debug.println("Save botlogin");
        CaselessProperties.instance().store(false);

        if (SystemUtils.IS_OS_LINUX && System.getProperty("interactive") == null) {
            try {
                com.gmt2001.Console.debug.println("Delete PID");
                Files.deleteIfExists(Paths.get(Reflect.GetExecutionPath(), "PhantomBot." + this.getBotName() + ".pid"));
            } catch (IOException ex) {
                com.gmt2001.Console.err.printStackTrace(ex);
            }
        }

        com.gmt2001.Console.debug.println("Kill ExecutorService");
        ExecutorService.shutdown();

        this.print(this.getBotName() + " is exiting.");
    }

    @Handler
    public void command(CommandEvent event) {
        if (event.getCommand().equals("pbinternalping")) {
            event.handeled();
            if (this.tmi != null && this.tmi.connected()) {
                this.tmi.sendPing();
            }
        }
    }

    /**
     * Connected to Twitch.
     *
     * @param event
     */
    @SuppressWarnings({"removal"})
    @Handler
    public void ircJoinComplete(IrcJoinCompleteEvent event) {
        if (this.joined) {
            com.gmt2001.Console.debug.println("ircJoinComplete::joined::" + this.getChannelName());
            return;
        }

        this.joined = true;

        com.gmt2001.Console.debug.println("ircJoinComplete::" + this.getChannelName());

        com.gmt2001.Console.debug.println("TwitchValidate.hasAPIScope(channel:moderate)=" + (TwitchValidate.instance().hasAPIScope("channel:moderate") ? "t" : "f"));
        com.gmt2001.Console.debug.println("TwitchValidate.hasAPIScope(channel:read:redemption)=" + (TwitchValidate.instance().hasAPIScope("channel:read:redemptions") ? "t" : "f"));

        /* Load the caches for each channels */
        com.gmt2001.Console.debug.println("Init Caches");
        this.twitchTeamCache = TwitchTeamsCache.instance(this.getChannelName());
        this.emotesCache = EmotesCache.instance();
        this.followersCache = FollowersCache.instance();
        this.viewerListCache = ViewerListCache.instance(this.getChannelName());

        DonationsCache.instance();
        this.tipeeeStreamCache = TipeeeStreamCache.instance();
        this.streamElementCache = StreamElementsCache.instance();
        this.socialPoller = SocialPoller.instance();

        /* Export these to the $. api for the sripts to use */
        RhinoRuntime.ExposePropertyToScripts("twitchteamscache", this.twitchTeamCache);
        RhinoRuntime.ExposePropertyToScripts("emotes", this.emotesCache);
        RhinoRuntime.ExposePropertyToScripts("followers", this.followersCache);
        RhinoRuntime.ExposePropertyToScripts("usernameCache", this.viewerListCache);

        com.gmt2001.Console.debug.println("Init EventSub");
        EventSub.instance();
    }

    /**
     * Handle commands
     *
     * @param username
     * @param command
     * @return The {@link CommandEvent} that was posted, which can be used to get the outcome of the command
     */
    public CommandEvent handleCommand(String username, String command) {
        String arguments = "";

        /* Does the command have arguments? */
        if (command.contains(" ")) {
            String commandString = command;
            command = commandString.substring(0, commandString.indexOf(" "));
            arguments = commandString.substring(commandString.indexOf(" ") + 1);
        }

        CommandEvent event = new CommandEvent(username, command, arguments);
        EventBus.instance().postAsync(event);

        return event;
    }

    /**
     * Handle commands
     *
     * @param username
     * @param command
     */
    public void handleCommandSync(String username, String command) {
        String arguments = "";

        /* Does the command have arguments? */
        if (command.contains(" ")) {
            String commandString = command;
            command = commandString.substring(0, commandString.indexOf(" "));
            arguments = commandString.substring(commandString.indexOf(" ") + 1);
        }
        EventBus.instance().post(new CommandEvent(username, command, arguments));
    }

    /**
     * Load up main
     *
     * @param args
     * @throws java.io.IOException
     */
    public static void main(String[] args) throws IOException {
        System.setProperty("io.netty.noUnsafe", "true");

        if (Float.parseFloat(System.getProperty("java.specification.version")) < (float) 17 || Float.parseFloat(System.getProperty("java.specification.version")) >= (float) 20) {
            System.out.println("Detected Java " + System.getProperty("java.version") + ". " + "PhantomBot requires Java 17, 18, or 19.");
            PhantomBot.exitError();
        }

        /* Print the user dir */
        com.gmt2001.Console.out.println("The working directory is: " + Reflect.GetExecutionPath());

        com.gmt2001.Console.out.println("Detected Java " + System.getProperty("java.version") + " running on "
                + System.getProperty("os.name") + " " + System.getProperty("os.version")
                + " (" + System.getProperty("os.arch") + ")");

        CaselessCommandLineArguments.instance().load(args);

        /* If prompted, now that the version has been reported, exit. */
        if (CaselessCommandLineArguments.instance().getPropertyAsBoolean("--version", false)
                || CaselessCommandLineArguments.instance().getPropertyAsBoolean("-v", false)) {
            com.gmt2001.Console.out.println("PhantomBot Version: " + RepoVersion.getPhantomBotVersion() + " (" + RepoVersion.getRepoVersion() + ")");
            PhantomBot.exitOK();
        }

        CaselessProperties startProperties = ConfigurationManager.getConfiguration();

        if (startProperties.containsKey(ConfigurationManager.PROP_IS_PTERODACTYL)
            && !CaselessCommandLineArguments.instance().getPropertyAsBoolean(ConfigurationManager.PROP_PTERODACTYL_FIX, false)) {
                com.gmt2001.Console.warn.println("Found pterodactyl installation. The eggs have incorrect launch parameters. Restarting with the correct launch parameters");
                com.gmt2001.Console.warn.println();
            List<List<String>> commands = List.of(
                List.of("chmod", "u+x", Paths.get(Reflect.GetExecutionPath(), "launch-service.sh").toString()),
                List.of(Paths.get(Reflect.GetExecutionPath(), "launch-service.sh").toString(), ConfigurationManager.PROP_PTERODACTYL_FIX)
            );
            File dir = Paths.get(Reflect.GetExecutionPath()).toFile();

            int lastExit = 1;
            try {
                for (List<String> cmd : commands) {
                    ProcessBuilder pb = new ProcessBuilder(cmd);
                    lastExit = pb.directory(dir).inheritIO().start().waitFor();
                }
            } catch (Exception ex) {
                com.gmt2001.Console.err.printStackTrace(ex, Map.of("_____report", false));
                System.exit(1);
            }

            System.exit(lastExit);
            return;
        }

        setStaticFields(startProperties);

        EventBus.instance().postAsync(new PropertiesLoadedEvent());

        /* Start PhantomBot */
        PhantomBot.instance = new PhantomBot();
    }

    private static void setStaticFields(CaselessProperties startProperties) {
        /* Check to enable debug mode */
        /**
         * @botproperty debugon - If `true`, enables debug output. Default `false`
         * @botpropertytype debugon Boolean
         * @botpropertycatsort debugon 10 900 Debug
         */
        PhantomBot.setDebugging(ConfigurationManager.getBoolean(startProperties, ConfigurationManager.PROP_DEBUGON, false));
        /* Check to enable debug to File */
        /**
         * @botproperty debuglog - If `true`, debug output is sent to log only, not the console. Default `false`
         * @botpropertytype debuglog Boolean
         * @botpropertycatsort debuglog 20 900 Debug
         */
        PhantomBot.setDebuggingLogOnly(ConfigurationManager.getBoolean(startProperties, ConfigurationManager.PROP_DEBUGLOG, false));
        /* Check to enable Script Reloading */
        /**
         * @botproperty reloadscripts - If `true`, scripts which are changed while the bot is running will be reloaded. Default `false`
         * @botpropertytype reloadscripts Boolean
         * @botpropertycatsort reloadscripts 150 50 Misc
         * @botpropertyrestart reloadscripts
         */
        PhantomBot.setReloadScripts(ConfigurationManager.getBoolean(startProperties, ConfigurationManager.PROP_RELOADSCRIPTS, false));
        /* Check to silence the loading of scripts at startup. */
        /**
         * @botproperty silentscriptsload - If `true`, the script loading messages during startup are suppressed. Default `false`
         * @botpropertytype silentscriptsload Boolean
         * @botpropertycatsort silentscriptsload 200 50 Misc
         * @botpropertyrestart silentscriptsload
         */
        PhantomBot.setSilentScriptsLoad(ConfigurationManager.getBoolean(startProperties, ConfigurationManager.PROP_SILENTSCRIPTSLOAD, false));
        /* Check to enable Rhino Debugger */
        /**
         * @botproperty rhinodebugger - If `true`, enables the Rhino debugger console. Default `false`
         * @botpropertytype rhinodebugger Boolean
         * @botpropertycatsort rhinodebugger 1000 900 Debug
         * @botpropertyrestart rhinodebugger
         */
        PhantomBot.setEnableRhinoDebugger(ConfigurationManager.getBoolean(startProperties, ConfigurationManager.PROP_RHINODEBUGGER, false));
    }

    private static void setEnableRhinoDebugger(boolean enableRhinoDebugger) {
        if (enableRhinoDebugger) {
            com.gmt2001.Console.out.println("Rhino Debugger will be launched if system supports it.");
        }
        PhantomBot.enableRhinoDebugger = enableRhinoDebugger;
    }

    private static void setReloadScripts(boolean reloadScripts) {
        if (reloadScripts) {
            com.gmt2001.Console.out.println("Enabling Script Reloading");
        }
        PhantomBot.reloadScripts = reloadScripts;

    }

    private static void setSilentScriptsLoad(boolean silentScriptsLoad) {
        if (silentScriptsLoad) {
            com.gmt2001.Console.out.println("Enabling Silent Script Load");
        }
        PhantomBot.silentScriptsLoad = silentScriptsLoad;

    }

    /**
     * gen a random string
     *
     * @param length
     * @return
     */
    public static String generateRandomString(int length) {
        return generateRandomString(length, false);
    }

    public static String generateRandomString(int length, boolean allowSpecial) {
        String randomAllowed = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";

        if (allowSpecial) {
            randomAllowed += "-._~";
        }

        char[] randomChars = randomAllowed.toCharArray();
        char[] randomBuffer;

        randomBuffer = new char[length];
        SecureRandom random = new SecureRandom();

        for (int i = 0; i < randomBuffer.length; i++) {
            randomBuffer[i] = randomChars[random.nextInt(randomChars.length)];
        }

        return new String(randomBuffer);
    }

    public static String getOsSuffix() {
        String os = "";
        String osname = System.getProperty("os.name").toLowerCase();

        if (osname.contains("win")) {
            os = "-win";
        } else if (osname.contains("bsd")) {
            os = "-bot_only";
        } else if (System.getProperty("os.arch").equalsIgnoreCase("arm64") || System.getProperty("os.arch").equalsIgnoreCase("aarch64")) {
            os = "-arm64";
        } else if (System.getProperty("os.arch").toLowerCase().startsWith("arm")) {
            os = "-arm32";
        } else if (osname.contains("mac")) {
            os = "-mac";
        } else if (osname.contains("nix") || osname.contains("nux") || osname.contains("aix")) {
            os = "-lin";
        }

        if (os.isEmpty()) {
            os = "-bot_only";
        }

        return os;
    }

    /**
     * doCheckPhantomBotUpdate
     */
    private void doCheckPhantomBotUpdate() {
        if (RepoVersion.isEdgeBuild() || RepoVersion.isCustomBuild()) {
            this.getDataStore().del("settings", "newrelease_info");
        }
        ExecutorService.scheduleAtFixedRate(() -> {
            if (!RepoVersion.isEdgeBuild() && !RepoVersion.isCustomBuild()) {
                try {
                    if (RepoVersion.isNightlyBuild()) {
                        String latestNightly = HttpClient.get(URIUtil.create("https://raw.githubusercontent.com/PhantomBot/nightly-build/master/last_repo_version")).responseBody().trim();
                        if (latestNightly.equalsIgnoreCase(RepoVersion.getRepoVersion().trim())) {
                            this.getDataStore().del("settings", "newrelease_info");
                        } else {
                            ExecutorService.schedule(() -> {
                                this.print("");
                                this.print("New PhantomBot Nightly Build Detected: " + latestNightly);
                                this.print("Download Link: https://github.com/PhantomBot/nightly-build/raw/master/PhantomBot-nightly-bot.zip");
                                this.print("A reminder will be provided in 24 hours!");
                                this.print("");
                            }, 6000, TimeUnit.MILLISECONDS);

                            if (CaselessProperties.instance().getPropertyAsBoolean("webenable", true)) {
                                this.getDataStore().set("settings", "newrelease_info", "nightly-" + latestNightly + "|https://github.com/PhantomBot/nightly-build/raw/master/PhantomBot-nightly-bot.zip");
                            }
                        }
                    } else {
                        String[] newVersionInfo = GitHubAPIv3.CheckNewRelease();
                        if (newVersionInfo != null) {
                            ExecutorService.schedule(() -> {
                                this.print("");
                                this.print("New PhantomBot Release Detected: " + newVersionInfo[0]);
                                this.print("Release Changelog: https://github.com/PhantomBot/PhantomBot/releases/" + newVersionInfo[0]);
                                this.print("Download Link: " + newVersionInfo[1]);
                                this.print("A reminder will be provided in 24 hours!");
                                this.print("");
                            }, 6000, TimeUnit.MILLISECONDS);

                            if (CaselessProperties.instance().getPropertyAsBoolean("webenable", true)) {
                                this.getDataStore().set("settings", "newrelease_info", newVersionInfo[0] + "|" + newVersionInfo[1]);
                            }
                        } else {
                            this.getDataStore().del("settings", "newrelease_info");
                        }
                    }
                } catch (JSONException ex) {
                    com.gmt2001.Console.err.logStackTrace(ex);
                }
            }
        }, 0, 24, TimeUnit.HOURS);
    }

    /**
     * Set the twitch cache
     *
     * @param twitchCacheReady
     */
    public void setTwitchCacheReady(boolean twitchCacheReady) {
        PhantomBot.twitchCacheReady = twitchCacheReady;
        RhinoRuntime.ExposePropertyToScripts("twitchCacheReady", PhantomBot.twitchCacheReady);
    }

    /**
     * Backup the database, keeping so many days.
     */
    private void doBackupDB() {
        if (!Datastore2.instance().supportsBackup()) {
            return;
        }

        ExecutorService.scheduleAtFixedRate(() -> {
            Datastore2.instance().backup("phantombot.auto." + Datastore2.instance().backupFileName());

            try {
                Iterator<File> dirIterator = FileUtils.iterateFiles(new File("./dbbackup"), WildcardFileFilter.builder().setWildcards("phantombot.auto.*").get(), null);
                while (dirIterator.hasNext()) {
                    File backupFile = dirIterator.next();
                    /**
                     * @botproperty backupdbkeepdays - The number of days before a DB backup is deleted. Default `5`
                     * @botpropertycatsort backupdbkeepdays 410 30 Datastore
                     */
                    if (FileUtils.isFileOlder(backupFile, (System.currentTimeMillis() - (long) (CaselessProperties.instance().getPropertyAsInt("backupdbkeepdays", CaselessProperties.instance().getPropertyAsInt("backupsqlitekeepdays", 5)) * 864e5)))) {
                        FileUtils.deleteQuietly(backupFile);
                    }
                }
            } catch (Exception ex) {
                com.gmt2001.Console.err.println("Failed to clean up database backup directory: " + ex.getMessage());
            }
            /**
             * @botproperty backupdbhourfrequency - The number of hours between DB backups, if enabled. Default `24`
             * @botpropertycatsort backupdbhourfrequency 420 30 Datastore
             * @botpropertyrestart backupdbhourfrequency
             */
        }, 0, CaselessProperties.instance().getPropertyAsInt("backupdbhourfrequency", CaselessProperties.instance().getPropertyAsInt("backupsqlitehourfrequency", 24)), TimeUnit.HOURS);
    }

    /**
     * Method to export a Java list to a csv file.
     *
     * @param headers
     * @param values
     * @param fileName
     */
    public void toCSV(String[] headers, List<String[]> values, String fileName) {
        StringBuilder builder = new StringBuilder();
        FileOutputStream stream = null;

        // Append the headers.
        builder.append(String.join(",", headers)).append("\n");

        // Append all values.
        values.forEach((value) -> {
            builder.append(String.join(",", value)).append("\n");
        });

        // Write the data to a file.
        try {
            // Create a new stream.
            stream = new FileOutputStream(new File(fileName));

            // Write the content.
            stream.write(builder.toString().getBytes(Charset.forName("UTF-8")));
            stream.flush();
        } catch (IOException ex) {
            com.gmt2001.Console.err.println("Failed writing data to file [IOException]: " + ex.getMessage());
        } catch (SecurityException ex) {
            com.gmt2001.Console.err.println("Failed writing data to file [SecurityException]: " + ex.getMessage());
        } finally {
            if (stream != null) {
                try {
                    stream.close();
                } catch (IOException ex) {
                    com.gmt2001.Console.err.printStackTrace(ex);
                }
            }
        }
    }

    /**
     * End PhantomBot with an error state
     */
    public static void exitError() {
        System.exit(EXIT_STATUS_ERROR);
    }

    /**
     * End PhantomBot with an OK state
     */
    public static void exitOK() {
        System.exit(EXIT_STATUS_OK);
    }

    public static boolean getReloadScripts() {
        return reloadScripts;
    }

    public static boolean getSilentScriptsLoad() {
        return silentScriptsLoad;
    }

    public static boolean getEnableDebugging() {
        return enableDebugging;
    }

    public static boolean getEnableDebuggingLogOnly() {
        return enableDebuggingLogOnly;
    }

    public static boolean getEnableRhinoDebugger() {
        return enableRhinoDebugger;
    }

    public static String getTimeZone() {
        /**
         * @botproperty logtimezone - The timezone for timestamps in the log. Must be a valid IANA Time Zone Database name. Default `GMT`
         * @botpropertycatsort logtimezone 60 50 Misc
         */
        String tz = CaselessProperties.instance().getProperty("logtimezone", "GMT");

        if (tz == null || tz.isBlank()) {
            return "GMT";
        }

        return tz;
    }

    public static ZoneId getTimeZoneId() {
        try {
            ZoneId zoneId = ZoneId.of(getTimeZone());

            if (zoneId == null) {
                return ZoneId.systemDefault();
            }

            return zoneId;
        } catch (DateTimeException ex) {
            com.gmt2001.Console.err.printStackTrace(ex, Map.of("_____report", false));
            com.gmt2001.Console.err.println("Invalid TimeZone. Please make sure your TimeZone ID is formatted according to the 'TZ identifier' column on this Wikipedia page: https://en.wikipedia.org/wiki/List_of_tz_database_time_zones");
            return ZoneId.systemDefault();
        }
    }

    public static boolean isInExitState() {
        return isInExitState;
    }

    public void setSession(TwitchSession session) {
        this.session = session;
    }

    public WsPanelHandler panelhandler() {
        return this.panelHandler;
    }
}
