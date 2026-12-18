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
package tv.phantombot.panel.PanelUser;

import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Map.Entry;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONStringer;

import com.mcawful.CustomPanelManifestRegistry;
import com.mcawful.PanelPasskeyHandler;
import com.mcawful.PanelSessionManager;
import com.mcawful.social.SocialPlatformRegistry;

import tv.phantombot.CaselessProperties;
import tv.phantombot.CaselessProperties.Transaction;
import tv.phantombot.PhantomBot;
import tv.phantombot.panel.WsPanelHandler;

/**
 * {@link PanelUser Panel user} management for the web panel and websocket
 *
 * @author Sartharon
 */
public final class PanelUserHandler {
    /**
     * Sections on the panel to which a user can be granted permissions to
     * 
     * @implNote All section names MUST be lowercase in this variable
     */
    private static final String[] PANEL_SECTIONS = {
            "alerts",
            "audio",
            "commands",
            "consolecommands",
            "dashboard",
            "discord",
            "extra",
            "games",
            "giveaways",
            "history",
            "keywords & emotes",
            "loyalty",
            "moderation",
            "permissions",
            "quotes",
            "ranking",
            "settings",
            "stream overlay",
            "timers",
            "youtube player"
    };

    /**
     * Mappings of alternate section names to standard section names
     * 
     * @implNote All section names MUST be lowercase in this variable
     */
    private static final Map<String, String> SECTION_ALIASES = Map.of(
            "keywords", "keywords & emotes",
            "overlay", "stream overlay",
            "youtube", "youtube player"
    );

    /**
     * Database tables that are generally called on the panel and are allowed with
     * {@link Permission#READ_ONLY read only permission}
     * 
     * @implNote All table names MUST be lowercase in this variable
     */
    private static final List<String> READ_ONLY_TABLES = List.of("paneluser", "settings", "groups", "panelsettings",
            "paneldata", "modules", "command");
    /**
     * {@link PANEL_SECTIONS Sections} and their respectively called scripts on the
     * panel
     * 
     * @implNote All section and script names MUST be lowercase in this variable
     */
    private static final Map<String, List<String>> PANEL_SECTION_SCRIPTS = Map.ofEntries(
            Map.entry("alerts", List.of(
                    "donationscache.java",
                    "./systems/greetingsystem.js",
                    "./handlers/followhandler.js",
                    "./handlers/subscribehandler.js",
                    "./handlers/bitshandler.js",
                    "./handlers/cliphandler.js",
                    "./systems/greetingsystem.js",
                    "./systems/welcomesystem.js",
                    "./handlers/donationhandler.js",
                    "./handlers/raidhandler.js",
                    "./handlers/tipeeestreamhandler.js",
                    "./handlers/streamelementshandler.js")),
            Map.entry("audio", List.of(
                    "./core/commandcooldown.js",
                    "./systems/audiopanelsystem.js")),
            Map.entry("commands", List.of(
                    "./commands/customcommands.js",
                    "./core/commandcooldown.js",
                    "./core/commandregister.js")),
            Map.entry("dashboard", List.of(
                    "./core/panelhandler.js")),
            Map.entry("discord", List.of(
                    "./discord/commands/customcommands.js",
                    "./discord/core/moderation.js",
                    "./core/logging.js",
                    "./discord/commands/customCommands",
                    "./discord/core/commandcooldown.js",
                    "./discord/games/8ball.js",
                    "./discord/games/gambling.js",
                    "./discord/games/kill.js",
                    "./discord/games/random.js",
                    "./discord/games/roll.js",
                    "./discord/games/roulette.js",
                    "./discord/games/slotmachine.js",
                    "./discord/handlers/bitshandler.js",
                    "./discord/handlers/cliphandler.js",
                    "./discord/handlers/followhandler.js",
                    "./discord/handlers/keywordhandler.js",
                    "./discord/handlers/raidhandler.js",
                    "./discord/handlers/streamelementshandler.js",
                    "./discord/handlers/streamhandler.js",
                    "./discord/handlers/streamlabshandler.js",
                    "./discord/handlers/subscribehandler.js",
                    "./discord/handlers/tipeeestreamhandler.js",
                    "./discord/systems/greetingssystem.js")),
            Map.entry("extra", List.of(
                    "./systems/bettingsystem.js",
                    "./systems/commercialsystem.js",
                    "./commands/deathctrcommand.js",
                    "./commands/dualstreamcommand.js",
                    "./commands/highlightcommand.js",
                    "./systems/pollsystem.js",
                    "./systems/queuesystem.js")),
            Map.entry("games", List.of(
                    "./games/adventuresystem.js",
                    "./games/gambling.js",
                    "./games/killcommand.js",
                    "./games/random.js",
                    "./games/roll.js",
                    "./games/roulette.js",
                    "./games/slotmachine.js",
                    "./games/8ball.js")),
            Map.entry("giveaways", List.of(
                    "./systems/auctionsystem.js",
                    "./systems/rafflesystem.js",
                    "./systems/ticketrafflesystem.js")),
            Map.entry("history", List.of()),
            Map.entry("keywords & emotes", List.of(
                    "./handlers/emojihandler.js",
                    "./handlers/emotesbttvhandler.js",
                    "./handlers/emotesffzhandler.js",
                    "./handlers/keywordemoteshandler.js",
                    "./handlers/keywordhandler.js")),
            Map.entry("loyalty", List.of(
                    "./handlers/channelpointshandler.js",
                    "./systems/pointsystem.js")),
            Map.entry("moderation", List.of()),
            Map.entry("permissions", List.of()),
            Map.entry("quotes", List.of("./systems/quotesystem.js")),
            Map.entry("ranking", List.of("./systems/rankssystem.js")),
            Map.entry("settings", List.of(
                    "./systems/ranksystem.js",
                    "./core/corecommands.js",
                    "./discord/core/commandcooldown.js",
                    "./core/commandcooldown.js",
                    "./core/logging.js")),
            Map.entry("stream overlay", List.of()),
            Map.entry("timers", List.of("./systems/noticesystem.js")),
            Map.entry("youtube player", List.of()));
    /**
     * {@link PANEL_SECTIONS Sections} and specified tables that should be
     * explicitly checked against their permissions
     *
     * @implNote All section and table names MUST be lowercase in this variable
     */
    private static final Map<String, List<String>> PANEL_SECTION_TABLES = Map.ofEntries(
            Map.entry("alerts", List.of(
                    "greeting",
                    "greetingsettings",
                    "subscribehandler",
                    "bitssettings",
                    "clipssettings",
                    "raidsettings",
                    "welcome",
                    "welcome_disabled_users",
                    "donations",
                    "tipeeestreamhandler",
                    "streamelementshandler",
                    "bluesky",
                    "bluesky_mapping",
                    "bluesky_user_last_repost")),
            Map.entry("audio", List.of(
                    "audiocommands",
                    "audio_hooks")),
            Map.entry("commands", List.of(
                    "externalcommands",
                    "commandrestrictions",
                    "disabledcommands",
                    "hiddencommands",
                    "command",
                    "permcom",
                    "cooldown",
                    "aliases",
                    "pricecom",
                    "paycom",
                    "commandtoken",
                    "apisecrets",
                    "apisecretnames",
                    "apicommandsecrets")),
            Map.entry("dashboard", List.of(
                    "paneldata")),
            Map.entry("discord", List.of(
                    "discordcooldownsettings",
                    "discordcooldown",
                    "discordaliascom",
                    "discordkeywords",
                    "discordpermcom",
                    "discordcommands",
                    "discordpricecom",
                    "discordsettings",
                    "discordpermsobj",
                    "discordchannelcom",
                    "discordgambling",
                    "discordapicommandsecrets")),
            Map.entry("extra", List.of(
                    "queue",
                    "queuesettings",
                    "dualstreamcommand",
                    "bettingpanel",
                    "deaths",
                    "pollvotes",
                    "pollpanel",
                    "bettingsettings",
                    "commercialsettings",
                    "bettingvotes",
                    "highlights")),
            Map.entry("games", List.of(
                    "roulette",
                    "adventuresettings",
                    "slotmachine",
                    "slotmachineemotes",
                    "rollprizes",
                    "gambling",
                    "randomsettings")),
            Map.entry("giveaways", List.of(
                    "rafflelist",
                    "auctionsettings",
                    "trafflestate",
                    "rafflestate",
                    "traffleresults",
                    "trafflesettings",
                    "ticketslist",
                    "auctionresults",
                    "raffleresults",
                    "rafflesettings")),
            Map.entry("history", List.of(
                    "clipit",
                    "followeddate",
                    "outgoing_raids",
                    "incoming_raids")),
            Map.entry("keywords & emotes", List.of(
                    "keywords",
                    "keyword_emotes",
                    "coolkey")),
            Map.entry("loyalty", List.of(
                    "channelpointssettings",
                    "pointsettings",
                    "grouppoints",
                    "grouppointsoffline",
                    "points",
                    "time",
                    "timesettings")),
            Map.entry("moderation", List.of(
                    "blacklist",
                    "whitelist",
                    "chatmoderator")),
            Map.entry("permissions", List.of(
                    "groups",
                    "group")),
            Map.entry("quotes", List.of(
                    "quotes")),
            Map.entry("ranking", List.of(
                    "viewerranks",
                    "ranksmapping")),
            Map.entry("settings", List.of(
                    "modules",
                    "cooldownsettings",
                    "settings")),
            Map.entry("stream overlay", List.of(
                "alertpause",
                "overlay"
            )),
            Map.entry("timers", List.of(
                    "notices")),
            Map.entry("youtube player", List.of()));
    /**
     * Allowed commands with {@link Permission#READ_ONLY read only permission}
     */
    private static final List<String> READ_ONLY_COMMANDS = List.of("synconline silent", "reloadaudiopanelhooks");

    /**
     * Allowed sections with {@link Permission#READ_ONLY read only permission}
     *
     * @implNote All section names MUST be lowercase in this variable
     */
    private static final List<String> READ_ONLY_SECTIONS = List.of("dashboard");

    /**
     * If script is listed under the key section and args[0] is listed under the value list, then the script is allowed with {@link Permission#READ_ONLY read only permission}
     *
     * @implNote All section and argument values MUST be lowercase in this variable
     */
    private static final Map<String, List<String>> READ_ONLY_SECTION_SCRIPTS_WITH_ARG0 = Map.ofEntries(
        Map.entry("loyalty", List.of("redeemable-get-managed", "redeemable-reload-managed"))
    );

    /**
     * Case-insensitive list of scripts that are only allowed to be accessed by the config user
     */
    private static final List<String> CONFIG_USER_ONLY_SCRIPTS = List.of("donationscache.java", SocialPlatformRegistry.PANEL_SCRIPT);

    /**
     * Messages for use as responses to the web panel
     */
    public enum PanelMessage {
        /**
         * {@link PanelUser Panel user} could not be found
         */
        UserNotFound("User does not exist!", true),
        /**
         * {@link PanelUser Panel user} already exits
         */
        UserAlreadyExists("User already exists!", true),
        /**
         * {@link PanelUser Panel user} is disabled
         */
        UserIsDisabled("User is disabled!", true),
        /**
         * {@link PanelUser Panel user} originates from the botlogin.txt
         */
        UserIsConfig("The config user cannot be edited or removed!", true),
        /**
         * {@link PanelUser Panel user} could not be saved correctly
         */
        SaveError("Changes could not be saved!", true),
        /**
         * {@link PanelUser Panel user} is not allowed to manage other panel users
         */
        CanNotManageError("You are not allowed to manage other panel users!", true),
        /**
         * {@link PanelUser Panel user} is not allowed to manage other panel users
         */
        InsufficientPermissions("You are missing the required permissions to complete this operation!", true),
        /**
         * General Error/Error placeholder
         */
        Error("Unknown", true),
        /**
         * General Success/Success placeholder
         */
        Success("Success", false);

        private String message;
        private boolean isError;
        private String JSONkey;

        PanelMessage(String message, boolean isError) {
            this.message = message;
            this.isError = isError;
            this.JSONkey = isError ? "error" : "success";
        }

        /**
         * Gets the message intended for the web panel to be shown or handled there
         *
         * @return The message for the panel
         */
        public String getMessage() {
            return this.message;
        }

        /**
         * Indicates if the message is an error or success message
         *
         * @return {@code true} if this is message is an error message
         */
        public boolean isError() {
            return this.isError;
        }

        /**
         * Overrides the default message for each enum
         *
         * @param message the message which should replace the default message
         * @return {@code this}
         */
        protected PanelMessage setResponse(String message) {
            this.message = message;
            return this;
        }

        /**
         * Get the JSON key under which the message should be send to the web panel
         *
         * @return The JSON key under which the message should be send to the web panel
         */
        public String getJSONkey() {
            return this.JSONkey;
        }
    }

    /**
     * {@link PanelUser Panel user} web panel and websocket permission
     */
    public enum Permission {
        /**
         * Read and write access
         */
        READ_WRITE(1, "Full Access"),
        /**
         * Read only access
         */
        READ_ONLY(2, "Read Only");

        private int value;
        private String displayName;

        Permission(int value, String displayName) {
            this.value = value;
            this.displayName = displayName;
        }

        /**
         * The permissions value
         *
         * @return The permissions value
         */
        public int getValue() {
            return this.value;
        }

        /**
         * The permissions display name
         *
         * @return The permissions display name
         */
        public String getDisplayName() {
            return this.displayName;
        }

        /**
         * Get a permission enum by it's {@link Permission#value value}
         *
         * @param value The permission's value to search for
         * @return The permission if it has been found; The {@link Permission#READ_ONLY
         *         default permission} otherwise
         */
        public static Permission getByValue(int value) {
            for (Permission permission : Permission.values()) {
                if (permission.getValue() == value) {
                    return permission;
                }
            }
            return Permission.READ_ONLY;
        }

        /**
         * Get a permission enum by it's {@link Permission#displayName display name}
         *
         * @param name The permission's name to search for
         * @return The permission if it has been found; The {@link Permission#READ_ONLY
         *         default permission} otherwise
         */
        public static Permission getByName(String name) {
            for (Permission permission : Permission.values()) {
                if (permission.getDisplayName().equals(name)) {
                    return permission;
                }
            }
            return Permission.READ_ONLY;
        }
    }

    /**
     * Checks if the {@link PanelUser panel user} is allowed to logon to the web
     * panel and/or use the websocket
     *
     * @param base64Token The user's login token in base64 from the HTTP-Headers
     * @param requestUri  The requested uri
     * @return {@code true} if the token is valid, the user is enabled and the user
     *         is allowed to access the uri; {@code false} otherwise
     * @see PanelUserHandler#checkLogin(String username, String password, String
     *      requestUri)
     */
    public static boolean checkLoginB64(String base64Token, String requestUri) {
        return checkLoginAndGetUserB64(base64Token, requestUri) != null;
    }

    /**
     * Checks if the {@link PanelUser panel user} is allowed to logon to the web
     * panel and/or use the websocket
     *
     * @param base64Token The user's login token in base64 from the HTTP-Headers
     * @param requestUri  The requested uri
     * @return A {@link PanelUser} if the user exists, is enabled and is allowed to
     *         access the uri; {@code null} otherwise
     * @see PanelUserHandler#checkLoginAndGetUser(String username, String password,
     *      String requestUri)
     */
    public static PanelUser checkLoginAndGetUserB64(String base64Token, String requestUri) {
        if (base64Token == null || base64Token.isEmpty()) {
            return null;
        }

        String userpass = new String(Base64.getDecoder().decode(base64Token));
        int colon = userpass.indexOf(':');
        if (colon < 0) {
            return null;
        }
        String username = userpass.substring(0, colon);
        String password = userpass.substring(colon + 1);

        return checkLoginAndGetUser(username, password, requestUri);
    }

    /**
     * Checks if the {@link PanelUser panel user} is allowed to logon to the web
     * panel and/or use the websocket
     *
     * @param username The user's username
     * @param password The user's password
     * @return {@code true} if the exists and is enabled; {@code false} otherwise
     * @see PanelUserHandler#checkLogin(String username, String password, String
     *      requestUri)
     */
    public static boolean checkLogin(String username, String password) {
        return checkLogin(username, password, null);
    }

    /**
     * Checks if the {@link PanelUser panel user} is allowed to logon to the web
     * panel and/or use the websocket
     *
     * @param username The user's username
     * @param password The user's password
     * @return A {@link PanelUser} if the user exists, is enabled and is allowed to
     *         access the uri; {@code null} otherwise
     * @see PanelUserHandler#checkLoginAndGetUser(String username, String password,
     *      String requestUri)
     */
    public static PanelUser checkLoginAndGetUser(String username, String password) {
        return checkLoginAndGetUser(username, password, null);
    }

    /**
     * Checks if the {@link PanelUser panel user} is allowed to logon to the web
     * panel and/or use the websocket
     *
     * @param username   The user's username
     * @param password   The user's password
     * @param requestUri The requested uri
     * @return {@code true} if the user exists, is enabled and is allowed to access
     *         the uri; {@code false} otherwise
     * @see PanelUserHandler#checkLoginAndGetUser(String username, String password,
     *      String requestUri)
     */
    public static boolean checkLogin(String username, String password, String requestUri) {
        return checkLoginAndGetUser(username, password, requestUri) != null;
    }

    /**
     * Checks if the {@link PanelUser panel user} is allowed to logon to the web
     * panel and/or use the websocket
     *
     * @param username   The user's username
     * @param password   The user's password
     * @param requestUri The requested uri
     * @return A {@link PanelUser} if the user exists, is enabled and is allowed to
     *         access the uri; {@code null} otherwise
     * @see PanelUser#LookupByUsername(String) exists
     * @see PanelUser#isEnabled()
     */
    public static PanelUser checkLoginAndGetUser(String username, String password, String requestUri) {
        PanelUser user = PanelUser.LookupByUsername(username);
        if (user == null || !user.isEnabled()) {
            return null;
        }

        if (!isUriAllowed(user, requestUri)) {
            return null;
        }

        // A user who signs in with passkeys only has no password that can match
        if (!user.isPasswordless() && password.equals(user.getPassword())) {
            recordLogin(user);
            return user;
        }

        return null;
    }

    /**
     * Stores the current time as the last login of a {@link PanelUser panel user}
     *
     * @param user The user who logged in
     * @see PanelUser#setLastLoginNOW()
     */
    public static void recordLogin(PanelUser user) {
        user.setLastLoginNOW();

        try {
            user.doupdate();
        } catch (Exception ex) {
            com.gmt2001.Console.err.printStackTrace(ex);
        }
    }

    /**
     * Checks if the {@link PanelUser panel user} is allowed to access a uri
     *
     * @param user       The user
     * @param requestUri The requested uri; {@code null} to skip the check
     * @return {@code true} if the user is allowed to access the uri
     */
    public static boolean isUriAllowed(PanelUser user, String requestUri) {
        if (requestUri != null) {
            if ((requestUri.contains("/setup/") || requestUri.contains("/oauth/"))
                    && (!user.isConfigUser() || !user.canManageUsers())) {
                return false;
            }
            if (requestUri.contains("/ytplayer/") && !(user.getPermission().containsKey("youtube player")
                    && user.getPermission().get("youtube player").equals(Permission.READ_WRITE))) {
                return false;
            }
        }

        return true;
    }

    /**
     * Checks if the {@link PanelUser panel user} is allowed to logon to the web
     * panel and/or use the websocket by his authentication token
     *
     * @param authToken The user's authentication token
     * @return A {@link PanelUser} if a user with that authentication token exists
     *         and is enabled; {@code null} otherwise
     * @see PanelUser#LookupByAuthToken(String)
     * @see PanelUser#isEnabled()
     */
    public static PanelUser checkAuthTokenAndGetUser(String authToken) {
        PanelUser user = PanelUser.LookupByAuthToken(authToken);
        if (user != null && user.isEnabled()) {
            return user;
        }

        return null;
    }

    /**
     * Get the authentication token for a {@link PanelUser panel user}
     *
     * @param username The user's username
     * @return The user's websocket authentication token if the user exists and is
     *         enabled; {@code null} otherwise
     * @see PanelUser#getAuthToken() token generation
     * @see WsPanelHandler#handleFrame() token usage
     * @see PanelUser#LookupByUsername(String) exists
     * @see PanelUser#isEnabled()
     */
    public static String getUserAuthToken(String username) {
        PanelUser user = PanelUser.LookupByUsername(username);
        if (user == null) {
            return null;
        }

        if (!user.isEnabled()) {
            return null;
        }

        return user.getAuthToken();
    }

    /**
     * Changes a {@link PanelUser panel user's} password
     * <br />
     * <br />
     * Only existing and {@link PanelUser#canBeEdited() editable} {@link PanelUser
     * panel users} can have their password changed
     *
     * @param username
     * @param currentPassword
     * @param newPassword
     * @return The fitting {@link PanelMessage panel message}
     * @see PanelUser#LookupByUsername(String) exists
     */
    public static PanelMessage changePassword(String username, String currentPassword, String newPassword) {
        PanelUser user = PanelUser.LookupByUsername(username);
        if (user == null) {
            return PanelMessage.UserNotFound;
        }

        if (!user.canBeEdited()) {
            return PanelMessage.UserIsConfig;
        }

        if (!currentPassword.equals(user.getPassword())) {
            return PanelMessage.Error.setResponse("Invalid password!");
        }

        user.changePassword(newPassword);

        try {
            user.doupdate();
        } catch (Exception ex) {
            com.gmt2001.Console.err.printStackTrace(ex);
            return PanelMessage.SaveError;
        }

        return PanelMessage.Success.setResponse("Password changed successfully");
    }

    /**
     * Creates a new {@link PanelUser panel user} with full access {@link Permission
     * permissions} to all panel sections if the user does not exist
     *
     * @param username The user's name
     * @param enabled  {@code true} if the user should be enabled; {@code false}
     *                 otherwise
     * @return The fitting {@link PanelMessage panel message}
     * @see PanelUser#create(String, Permission, boolean) User Creation
     * @see PanelUser#LookupByUsername(String) exists
     */
    public static PanelMessage createNewUser(String username, boolean enabled) {
        return createNewUser(username, PanelUserHandler.getFullAccessPermissions(), enabled, true, true);
    }

    /**
     * Creates a new {@link PanelUser panel user} if the user does not exist
     *
     * @param username       The user's name
     * @param permission     The user's {@link Permission#getDisplayName()
     *                       permissions display name}
     * @param enabled        {@code true} if the user should be enabled;
     *                       {@code false} otherwise
     * @param canManageUsers {@code true} to allow the user to manage other users;
     *                       {@code false} to prohibit this
     * @param canRestartBot  {@code true} to allow the user to restart the bot via
     *                       the panel; {@code false} to prohibit this
     * @return The fitting {@link PanelMessage panel message}
     * @see PanelUser#create(String, Permission, boolean) User Creation
     * @see PanelUser#LookupByUsername(String) exists
     */
    public static PanelMessage createNewUser(String username, JSONArray jsoPermissions, boolean enabled,
            boolean canManageUsers, boolean canRestartBot) {
        return createNewUser(username, getPermissionsFromJSON(jsoPermissions), enabled, canManageUsers, canRestartBot);
    }

    /**
     * Creates a new {@link PanelUser panel user} if the user does not exist
     *
     * @param username       The user's name
     * @param permission     The user's {@link Permission permissions}
     * @param enabled        {@code true} if the user should be enabled;
     *                       {@code false} otherwise
     * @param canManageUsers {@code true} to allow the user to manage other users;
     *                       {@code false} to prohibit this
     * @param canRestartBot  {@code true} to allow the user to restart the bot via
     *                       the panel; {@code false} to prohibit this
     * @return The fitting {@link PanelMessage panel message}
     * @see PanelUser#create(String, Permission, boolean) User Creation
     * @see PanelUser#LookupByUsername(String) exists
     */
    public static PanelMessage createNewUser(String username, Map<String, Permission> permissions, boolean enabled,
            boolean canManageUsers, boolean canRestartBot) {
        if (PanelUser.UserExists(username)) {
            return PanelMessage.UserAlreadyExists;
        }

        String password;
        try {
            // Passkeys can be left under a name that was used by a login from botlogin.txt, a new user must not inherit them
            PanelPasskeyHandler.deletePasskeys(username);
            password = PanelUser.create(username, permissions, enabled, canManageUsers, canRestartBot);
        } catch (Exception ex) {
            com.gmt2001.Console.err.printStackTrace(ex);
            return PanelMessage.SaveError;
        }

        return PanelMessage.Success.setResponse(password);
    }

    /**
     * Deletes a {@link PanelUser panel user} and their passkeys
     * <br />
     * <br />
     * Only existing and {@link PanelUser#canBeEdited() editable} {@link PanelUser
     * panel users} can be deleted
     *
     * @param username The user's name which should be deleted
     * @return The fitting {@link PanelMessage panel message}
     * @see PanelUser#dodelete() User deletion
     * @see PanelUser#LookupByUsername(String) exists
     */
    public static PanelMessage deleteUser(String username) {
        PanelUser user = PanelUser.LookupByUsername(username);
        if (user == null) {
            return PanelMessage.UserNotFound;
        }

        if (!user.canBeEdited()) {
            return PanelMessage.UserIsConfig;
        }

        try {
            // Passkeys go first, so a failure leaves the user in place and nothing half done
            PanelPasskeyHandler.deletePasskeys(username);
            user.dodelete();
        } catch (Exception ex) {
            com.gmt2001.Console.err.printStackTrace(ex);
            return PanelMessage.SaveError;
        }

        return PanelMessage.Success.setResponse("User successfully deleted");
    }

    private static Map<String, Permission> getPermissionsFromJSON(JSONArray jsoPermissions) {
        Map<String, Permission> permissions = new HashMap<>();
        if (jsoPermissions == null) {
            return permissions;
        }

        for (int i = 0; i < jsoPermissions.length(); i++) {
            JSONObject permissionObj = jsoPermissions.getJSONObject(i);
            String section = permissionObj.getString("section");
            Permission permission = Permission.getByName(permissionObj.getString("permission"));
            permissions.put(section, permission);
        }

        return permissions;
    }

    /**
     * Changes a {@link PanelUser panel user's} properties
     * <br />
     * <br />
     * Only existing and {@link PanelUser#canBeEdited() editable} {@link PanelUser
     * panel users} can be deleted
     *
     * @param currentUsername The user's name which should be edited
     * @param newUsername     The user's new name; {@code null} to not change the
     *                        username
     * @param permission      The user's new {@link Permission permissions};
     *                        {@code null} to not change the {@link Permission
     *                        permission}
     * @param enabled         {@code true} to enable the user; {@code false} to
     *                        disable the user
     * @param canManageUsers  {@code true} to allow the user to manage other users;
     *                        {@code false} to prohibit this
     * @param canRestartBot   {@code true} to allow the user to restart the bot via
     *                        the panel; {@code false} to prohibit this
     * @return The fitting {@link PanelMessage panel message}
     * @see PanelUser#LookupByUsername(String) exists
     */
    public static PanelMessage editUser(String currentUsername, String newUsername, JSONArray jsoPermissions,
            boolean enabled, boolean canManageUsers, boolean canRestartBot) {
        return editUser(currentUsername, newUsername, getPermissionsFromJSON(jsoPermissions), enabled,
                Boolean.valueOf(canManageUsers), Boolean.valueOf(canRestartBot));
    }

    /**
     * Changes a {@link PanelUser panel user's} properties
     * <br />
     * <br />
     * Only existing and {@link PanelUser#canBeEdited() editable} {@link PanelUser
     * panel users} can be deleted
     *
     * @param currentUsername The user's name which should be edited
     * @param newUsername     The user's new name; {@code null} to not change the
     *                        username
     * @param permission      The user's new {@link Permission permission};
     *                        {@code null} to not change the {@link Permission
     *                        permissions}
     * @param enabled         {@code true} to enable the user; {@code false} to
     *                        disable the user
     * @param canManageUsers  {@code true} to allow the user to manage other users;
     *                        {@code false} to prohibit this
     * @param canRestartBot   {@code true} to allow the user to restart the bot via
     *                        the panel; {@code false} to prohibit this
     * @return The fitting {@link PanelMessage panel message}
     * @see PanelUser#LookupByUsername(String) exists
     */
    public static PanelMessage editUser(String currentUsername, String newUsername, Map<String, Permission> permissions,
            boolean enabled, Boolean canManageUsers, Boolean canRestartBot) {
        PanelUser user = PanelUser.LookupByUsername(currentUsername);
        if (user == null) {
            return PanelMessage.UserNotFound;
        }

        if (!user.canBeEdited()) {
            return PanelMessage.UserIsConfig;
        }

        if (newUsername != null && !currentUsername.equals(newUsername)) {
            if (PanelUser.UserExists(newUsername)) {
                return PanelMessage.UserAlreadyExists;
            }
            user.changeUsername(newUsername);
        }

        user.setEnabled(enabled);

        if (permissions != null && !permissions.isEmpty()) {
            user.setPermission(permissions);
        }

        if (canManageUsers != null) {
            user.setManageUserPermission(canManageUsers.booleanValue());
        }

        if (canRestartBot != null) {
            user.setRestartPermission(canRestartBot.booleanValue());
        }

        try {
            user.doupdate();
            // Only move the passkeys once the new name is really in use, or they would be left without an owner
            if (newUsername != null && !currentUsername.equals(newUsername) && PanelUser.UserExists(newUsername)) {
                PanelPasskeyHandler.renamePasskeys(currentUsername, newUsername);
            }

            if (!enabled) {
                PanelSessionManager.revokeUser(currentUsername);
            }
        } catch (Exception ex) {
            com.gmt2001.Console.err.printStackTrace(ex);
            return PanelMessage.SaveError;
        }

        return PanelMessage.Success.setResponse("User successfully edited");
    }

    /**
     * Changes a {@link PanelUser panel user's} properties
     * <br />
     * <br />
     * Only existing and {@link PanelUser#canBeEdited() editable} {@link PanelUser
     * panel users} can be deleted
     *
     * @param currentUsername The user's name which should be edited
     * @param newUsername     The user's new name; {@code null} to not change the
     *                        username
     * @param permission      The user's new {@link Permission permission};
     *                        {@code null} to not change the {@link Permission
     *                        permissions}
     * @param enabled         {@code true} to enable the user; {@code false} to
     *                        disable the user
     * @return The fitting {@link PanelMessage panel message}
     * @see PanelUser#LookupByUsername(String) exists
     */
    public static PanelMessage editUser(String currentUsername, String newUsername, Map<String, Permission> permissions,
            boolean enabled) {
        return editUser(currentUsername, newUsername, permissions, enabled, null, null);
    }

    /**
     * Resets a {@link PanelUser panel user's} password, removes their passkeys,
     * ends their passkey sessions and retires their websocket token
     * <br />
     * <br />
     * Only existing and {@link PanelUser#canBeEdited() editable} {@link PanelUser
     * panel users} can have their passwords reset
     *
     * @param username The user's name who's password should be reset
     * @return The new random password
     * @see PanelUser#LookupByUsername(String) exists
     * @see PanelUser#generateNewPassword() password generation
     */
    public static PanelMessage resetPassword(String username) {
        PanelUser user = PanelUser.LookupByUsername(username);
        if (user == null) {
            return PanelMessage.UserNotFound;
        }

        if (!user.canBeEdited()) {
            return PanelMessage.UserIsConfig;
        }

        String password = user.generateNewPassword();

        try {
            // A reset must lock out anyone who had access, so passkeys can not be left behind. They go first, so a
            // failure does not leave the user with a new password that was never shown
            PanelPasskeyHandler.deletePasskeys(username);
            // The websocket token is a login of its own, a new one is issued at the next login
            user.setToken(null);
            user.doupdate();
        } catch (Exception ex) {
            com.gmt2001.Console.err.printStackTrace(ex);
            return PanelMessage.SaveError;
        }

        return PanelMessage.Success.setResponse(password);
    }

    /**
     * Turns off signing in with a password for a {@link PanelUser panel user}, who then signs in with passkeys only.
     * Their websocket token is retired, so a device that signed in with the password loses access too
     * <br />
     * <br />
     * The caller must have made sure the request comes from the user, on a connection signed in with a passkey
     *
     * @param user The user
     * @return The fitting {@link PanelMessage panel message}
     */
    public static PanelMessage removePassword(PanelUser user) {
        if (!user.canBeEdited()) {
            return PanelMessage.UserIsConfig;
        }

        user.removePassword();

        try {
            user.doupdate();
        } catch (Exception ex) {
            com.gmt2001.Console.err.printStackTrace(ex);
            return PanelMessage.SaveError;
        }

        return PanelMessage.Success.setResponse("Password sign-in turned off");
    }

    /**
     * Sets a password for a {@link PanelUser panel user} who signs in with passkeys only
     * <br />
     * <br />
     * No current password is asked for, so the caller must have made sure the request comes from the user, on a
     * connection that proves it
     *
     * @param user The user
     * @param newPassword The new password, as a hex-encoded SHA-256
     * @return The fitting {@link PanelMessage panel message}
     */
    public static PanelMessage setPassword(PanelUser user, String newPassword) {
        if (!user.canBeEdited()) {
            return PanelMessage.UserIsConfig;
        }

        if (!user.isPasswordless()) {
            return PanelMessage.Error.setResponse("You already have a password, use Change Password instead");
        }

        if (newPassword == null || !newPassword.matches("[0-9a-f]{64}")) {
            return PanelMessage.Error.setResponse("Invalid password!");
        }

        user.changePassword(newPassword);

        try {
            user.doupdate();
        } catch (Exception ex) {
            com.gmt2001.Console.err.printStackTrace(ex);
            return PanelMessage.SaveError;
        }

        return PanelMessage.Success.setResponse("Password set");
    }

    /**
     * Checks if the logins from botlogin.txt can only sign in with a passkey
     *
     * @return {@code true} if panelpasswordless is on
     */
    public static boolean isConfigPasswordless() {
        return CaselessProperties.instance().getPropertyAsBoolean("panelpasswordless", false);
    }

    /**
     * Turns on panelpasswordless and removes panelpassword, after the main login from botlogin.txt added a passkey with
     * a setup link. Also replaces webauth, the websocket token that its password logins were given. Saving the settings
     * reloads them, so this applies at once
     */
    public static void setConfigPasswordless() {
        Transaction t = CaselessProperties.instance().startTransaction();
        t.setProperty("panelpasswordless", true);
        t.remove("panelpassword");
        t.setProperty("webauth", PhantomBot.generateRandomString(30));
        t.commit();
    }

    /**
     * The password of the logins from botlogin.txt, for the pages that check it themselves
     *
     * @return panelpassword; a random password that nobody knows while panelpasswordless is on
     */
    public static String getConfigPanelPassword() {
        return isConfigPasswordless() ? PhantomBot.generateRandomString(40) : CaselessProperties.instance().getProperty("panelpassword", "panel");
    }

    /**
     * The console line that tells how the panel login from botlogin.txt signs in
     *
     * @return the current panel password; or that it signs in with passkeys only
     */
    public static String getConfigPasswordLine() {
        return isConfigPasswordless() ? "The panel login signs in with passkeys only (panelpasswordless)"
                : "The current panel password is: " + CaselessProperties.instance().getProperty("panelpassword", "");
    }

    private static List<PanelUser> getAllUsers() {
        return PanelUser.GetAll();
    }

    /**
     * Adds the {@link PanelUser panel users} safe properties (username, isEnabled,
     * {@link Permission permissions}, creationDate, lastLogin) as an array to an
     * {@link JSONStringer JSONStringer} instance
     *
     * @param jsonObject The {@link JSONStringer JSONStringer} instance to which the
     *                   array should be added to
     * @see PanelUser#getUsername() username
     * @see PanelUser#isEnabled() isEnabled
     * @see PanelUser#getPermission() permissions
     * @see PanelUser#getCreationDate() creationDate
     * @see PanelUser#getLastLogin() lastLogin
     */
    public static void getAllUsersJSONObject(JSONStringer jsonObject) {
        jsonObject.array();
        for (PanelUser user : getAllUsers()) {
            jsonObject.object()
                    .key("username").value(user.getUsername())
                    .key("isEnabled").value(user.isEnabled())
                    .key("canManageUsers").value(user.canManageUsers())
                    .key("canRestartBot").value(user.canRestartBot())
                    .key("permission").value(user.getPermissionsToJSON(true))
                    .key("creationDate").value(user.getCreationDate())
                    .key("lastLogin").value(user.getLastLogin())
                    .endObject();
        }
        jsonObject.endArray();
    }

    /**
     * Adds the {@link Permission permissions} as an array to an {@link JSONStringer
     * JSONStringer} instance
     *
     * @param jsonObject The {@link JSONStringer JSONStringer} instance to which the
     *                   {@link Permission permissions} array should be added to
     */
    public static void getPermissionsJSONObject(JSONStringer jsonObject) {
        jsonObject.array();
        for (Permission perm : Permission.values()) {
            jsonObject.object()
                    .key("id").value(perm.getValue())
                    .key("permission").value(perm.getDisplayName())
                    .endObject();
        }
        jsonObject.endArray();
    }

    /**
     * Adds the {@link PanelUser panel user's} safe properties (username, isEnabled,
     * {@link Permission permissions}, hasSetPassword, {@link PanelUser.Type
     * userType}, passwordless) as an array to an {@link JSONStringer JSONStringer} instance
     *
     * @param username   The user's name which properties should be returned
     * @param jsonObject The {@link JSONStringer JSONStringer} instance to which the
     *                   user's properties should be added to
     * @see PanelUser#getUsername() username
     * @see PanelUser#isEnabled() isEnabled
     * @see PanelUser#getPermission() permissions
     * @see PanelUser#hasSetPassword() hasSetPassword
     * @see PanelUser#getUserType() userType
     * @see PanelUser#isPasswordless() passwordless
     */
    public static void getUserJSONObject(String username, JSONStringer jsonObject) {
        PanelUser user = PanelUser.LookupByUsername(username);
        if (user == null) {
            jsonObject.object().key(PanelMessage.UserNotFound.getJSONkey())
                    .value(PanelMessage.UserNotFound.getMessage()).endObject();
            return;
        }

        jsonObject.object().key("username").value(user.getUsername())
                .key("isEnabled").value(user.isEnabled())
                .key("canManageUsers").value(user.canManageUsers())
                .key("canRestartBot").value(user.canRestartBot())
                .key("permission").value(user.getPermissionsToJSON(true))
                .key("hasSetPassword").value(user.hasSetPassword())
                .key("passwordless").value(user.isPasswordless())
                .key("userType").value(user.getUserType().toString())
                .endObject();
    }

    /**
     * Adds the available {@link PANEL_SECTIONS panel sections} as an array to an
     * {@link JSONStringer JSONStringer} instance
     *
     * @param jsonObject The {@link JSONStringer JSONStringer} instance to which the
     *                   {@link PANEL_SECTIONS panel sections} should be added to
     */
    public static void getAllPanelSectionsJSONObject(JSONStringer jsonObject) {
        jsonObject.array();
        for (String section : PANEL_SECTIONS) {
            if (!PhantomBot.instance().hasDiscordToken() && section.equalsIgnoreCase("discord")) {
                continue;
            }
            jsonObject.value(section);
        }
        jsonObject.endArray();
    }

    /**
     * Gets a permissions map which includes full permission to all available
     * {@link PANEL_SECTIONS panel sections}
     */
    public static Map<String, Permission> getFullAccessPermissions() {
        return getAccessPermissions(true);
    }

    /**
     * Gets a permissions map which includes permission to all available
     * {@link PANEL_SECTIONS panel sections}
     *
     * @param full {@code true} for {@link Permission#READ_WRITE}; otherwise
     *             {@link Permission#READ_ONLY}
     */
    public static Map<String, Permission> getAccessPermissions(boolean full) {
        Map<String, Permission> permissions = new HashMap<>();
        for (String section : PANEL_SECTIONS) {
            if (!PhantomBot.instance().hasDiscordToken() && section.equalsIgnoreCase("discord")) {
                continue;
            }
            permissions.put(section, full ? Permission.READ_WRITE : Permission.READ_ONLY);
        }
        return permissions;
    }

    /**
     * Checks if a user is allowed to access a database table
     *
     * @param user          The {@link Paneluser user}
     * @param tablename     The tableName to be checked
     * @param section       The {@link PANEL_SECTIONS panel section} on which this
     *                      request was created
     * @param isWriteAction Indicates if the action is an action requiring
     *                      {@link Permission.READ_WRITE write permissions}
     * @return {@code true} if the user is allowed to access the table under the
     *         conditions; {@code false} otherwise
     */
    public static boolean checkPanelUserDatabaseAccess(PanelUser user, String tableName, String section,
            boolean isWriteAction) {
        final String lTableName = tableName.toLowerCase();
        if (!isWriteAction && READ_ONLY_TABLES.contains(lTableName)) {
            return true;
        }

        String fromManifestTable = CustomPanelManifestRegistry.panelSectionForTable(lTableName);
        if (fromManifestTable != null) {
            section = fromManifestTable;
            com.gmt2001.Console.debug.println("Auto-detected section " + section + " (custom manifest table)");
        } else if (section == null || section.isBlank()) {
            Optional<Entry<String, List<String>>> s = PANEL_SECTION_TABLES.entrySet().stream()
                    .filter(kv -> kv.getValue().contains(lTableName)).findFirst();
            if (s.isPresent()) {
                section = s.get().getKey();
                com.gmt2001.Console.debug.println("Auto-detected section " + section);
            }
        }

        boolean res = checkPanelUserSectionAccess(user, section, isWriteAction);
        if (!res) {
            com.gmt2001.Console.debug.println("Deny section " + (section == null ? "NULL" : section));
            com.gmt2001.Console.err
                    .println("Database access denied on table " + lTableName + " for user " + user.getUsername());
        }
        return res;
    }

    /**
     * Checks for alternate section names and converts them to standard section names
     * 
     * @param section The section to check
     * @return The normalized section name, in lower case
     */
    public static String sectionConvert(String section) {
        if (section == null) {
            return "";
        }

        String lowerSection = section.toLowerCase();
        return SECTION_ALIASES.getOrDefault(lowerSection, lowerSection);
    }

    /**
     * Checks if a user is allowed send websocket events to a specific script
     *
     * @param user    The {@link Paneluser user}
     * @param script  The script path being accessed
     * @param section The {@link PANEL_SECTIONS panel section} on which this request
     *                was created
     * @return {@code true} if the user is allowed access under the
     *         conditions; {@code false} otherwise
     */
    public static boolean checkPanelUserScriptAccess(PanelUser user, String script, String[] args, String section) {
        if (user.getUserType() == PanelUser.Type.CONFIG) {
            return true;
        }

        script = script.toLowerCase();
        for (String configOnlyScript: CONFIG_USER_ONLY_SCRIPTS) {
            if (script.equalsIgnoreCase(configOnlyScript)) {
                com.gmt2001.Console.err
                        .println("Script access denied to script " + script + " for user " + user.getUsername());
                return false;
            }
        }

        if (script.equalsIgnoreCase("restartrunner")) {
            if (user.canRestartBot()) {
                return true;
            }
            com.gmt2001.Console.err.println("Script access denied to script " + script + " with args: \""
                    + Arrays.toString(args) + "\" for user " + user.getUsername());
            return false;
        }

        section = sectionConvert(section);
        boolean isWriteAction = true;
        for (Map.Entry<String, List<String>> entry: READ_ONLY_SECTION_SCRIPTS_WITH_ARG0.entrySet()) {
            if (PANEL_SECTION_SCRIPTS.get(entry.getKey()).contains(script) && args.length > 0 &&
                entry.getValue().contains(args[0].toLowerCase())) {
                isWriteAction = false;
                break;
            }
        }
        
        if (READ_ONLY_SECTIONS.contains(section)) {
            isWriteAction = false;
        }

        String manifestSection = CustomPanelManifestRegistry.panelSectionForScript(script);
        boolean res;
        if (manifestSection != null) {
            res = checkPanelUserSectionAccess(user, manifestSection, isWriteAction);
        } else {
            res = PANEL_SECTION_SCRIPTS.containsKey(section) && PANEL_SECTION_SCRIPTS.get(section).contains(script)
                    && checkPanelUserSectionAccess(user, section, isWriteAction);
        }
        if (!res) {
            com.gmt2001.Console.err.println("Script access denied to script " + script + " with args: \""
                    + Arrays.toString(args) + "\" for user " + user.getUsername());
        }
        return res;
    }

    /**
     * Checks if a user has to access a {@link PANEL_SECTIONS panel section}
     *
     * @param user          The {@link Paneluser user}
     * @param section       The {@link PANEL_SECTIONS panel section} on which this
     *                      request was created
     * @param isWriteAction Indicates if the action is an action requiring
     *                      {@link Permission.READ_WRITE write permissions}
     * @return {@code true} if the user is allowed access under the
     *         conditions; {@code false} otherwise
     */
    public static boolean checkPanelUserSectionAccess(PanelUser user, String section, boolean isWriteAction) {
        if (user.getUserType() == PanelUser.Type.CONFIG) {
            return true;
        }

        if (section == null) {
            section = "";
        }

        section = sectionConvert(section);

        if (!isWriteAction && user.getPermission().containsKey(section)
                && (user.getPermission().get(section).equals(Permission.READ_ONLY)
                        || user.getPermission().get(section).equals(Permission.READ_WRITE))) {
            return true;
        }
        if (isWriteAction && user.getPermission().containsKey(section)
                && user.getPermission().get(section).equals(Permission.READ_WRITE)) {
            return true;
        }
        com.gmt2001.Console.err
                .println("Section access denied on section " + section + " for user " + user.getUsername());
        return false;
    }

    /**
     * Checks if a user is allowed to send a command to the bots modules
     *
     * @param user    The {@link Paneluser user}
     * @param command The command which has been sent by the user through the panel
     * @param section The {@link PANEL_SECTIONS panel section} on which this request
     *                was created
     * @return {@code true} if the user is allowed access under the
     *         conditions; {@code false} otherwise
     */
    public static boolean checkPanelUserCommandAccess(PanelUser user, String command, String section) {
        if (READ_ONLY_COMMANDS.contains(command.split(" ")[0])) {
            return checkPanelUserSectionAccess(user, section, false);
        }
        return checkPanelUserSectionAccess(user, section, true);
    }
}
