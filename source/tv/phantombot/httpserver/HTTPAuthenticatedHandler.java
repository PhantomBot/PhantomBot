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
package tv.phantombot.httpserver;

import com.gmt2001.PathValidator;
import com.gmt2001.httpwsserver.HttpRequestHandler;
import com.gmt2001.httpwsserver.HttpRequestHoldHandler;
import com.gmt2001.httpwsserver.HttpServerPageHandler;
import com.gmt2001.httpwsserver.auth.HttpAuthenticationHandler;
import com.gmt2001.httpwsserver.auth.HttpSharedTokenOrPasswordAuthenticationHandler;
import com.gmt2001.util.Reflect;
import com.scaniatv.LangFileUpdater;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.http.FullHttpRequest;
import io.netty.handler.codec.http.HttpMethod;
import io.netty.handler.codec.http.HttpResponseStatus;
import io.netty.handler.codec.http.QueryStringDecoder;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.Arrays;
import java.util.Locale;
import java.util.Objects;

import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONStringer;
import reactor.core.publisher.Mono;
import tv.phantombot.PhantomBot;
import tv.phantombot.event.command.CommandEvent;
import tv.phantombot.event.command.CommandResult;

/**
 *
 * @author gmt2001
 */
public class HTTPAuthenticatedHandler implements HttpRequestHandler {

    private static final String[] BLOCKED_DB_QUERY_TABLES = new String[]{"commandtoken", "apisecrets"};
    /**
     * How long to wait for the outcome of a command before replying with {@link CommandResult.Status#PENDING}
     */
    private static final Duration COMMAND_RESULT_TIMEOUT = Duration.ofSeconds(5);
    private HttpAuthenticationHandler authHandler;

    public HTTPAuthenticatedHandler(String webAuth, String myPassword) {
        this.authHandler = new HttpSharedTokenOrPasswordAuthenticationHandler(webAuth, myPassword);
    }

    public void updateAuth(String webAuth, String myPassword) {
        this.authHandler = new HttpSharedTokenOrPasswordAuthenticationHandler(webAuth, myPassword);
    }

    @Override
    public HttpRequestHandler register() {
        HttpServerPageHandler.registerHttpHandler("/authcheck", this);
        HttpServerPageHandler.registerHttpHandler("/dbquery", this);
        HttpServerPageHandler.registerHttpHandler("/games", this);
        HttpServerPageHandler.registerHttpHandler("/get-lang", this);
        HttpServerPageHandler.registerHttpHandler("/inistore", this);
        HttpServerPageHandler.registerHttpHandler("/lang", this);
        HttpServerPageHandler.registerHttpHandler("/logs", this);
        return this;
    }

    @Override
    public HttpAuthenticationHandler getAuthHandler() {
        return authHandler;
    }

    @Override
    public void handleRequest(ChannelHandlerContext ctx, FullHttpRequest req) {
        QueryStringDecoder qsd = new QueryStringDecoder(req.uri());

        // Must be before the PUT check, which would otherwise send a chat message or command
        if (qsd.path().startsWith("/authcheck")) {
            handleAuthCheck(ctx, req, qsd);
            return;
        }

        if (req.method().equals(HttpMethod.PUT)) {
            if (req.headers().contains("lang-path")) {
                putLang(ctx, req);
            } else {
                putIrc(ctx, req);
            }
            return;
        } else if (!req.method().equals(HttpMethod.GET)) {
            com.gmt2001.Console.debug.println("405 " + req.method().asciiName() + ": " + qsd.path());
            HttpServerPageHandler.sendHttpResponse(ctx, req, HttpServerPageHandler.prepareHttpResponse(HttpResponseStatus.METHOD_NOT_ALLOWED));
            return;
        }

        String path = qsd.path();

        if (path.startsWith("/dbquery")) {
            handleDbQuery(ctx, req, qsd);
            return;
        } else if (path.startsWith("/games")) {
            handleGames(ctx, req, qsd);
            return;
        } else if (path.startsWith("/get-lang") || path.startsWith("/lang")) {
            handleLang(ctx, req);
            return;
        } else if (path.startsWith("/inistore")) {
            handleIniStore(ctx, req, qsd);
            return;
        }

        try {
            Path p = Paths.get(".", path);

            if (!PathValidator.isValidPathWebAuth(p.toString()) || !p.toAbsolutePath().startsWith(Paths.get(Reflect.GetExecutionPath(), "./logs"))) {
                com.gmt2001.Console.debug.println("403 " + req.method().asciiName() + ": " + p.toString());
                HttpServerPageHandler.sendHttpResponse(ctx, req, HttpServerPageHandler.prepareHttpResponse(HttpResponseStatus.FORBIDDEN));
                return;
            }

            if (HttpServerPageHandler.checkFilePermissions(ctx, req, p, true)) {
                if (Files.isDirectory(p)) {
                    HttpServerPageHandler.listDirectory(ctx, req, p);
                } else {
                    com.gmt2001.Console.debug.println("200 " + req.method().asciiName() + ": " + p.toString() + " (" + p.getFileName().toString() + " = "
                            + HttpServerPageHandler.detectContentType(p.getFileName().toString()) + ")");
                    HttpServerPageHandler.sendHttpResponse(ctx, req, HttpServerPageHandler.prepareHttpResponse(HttpResponseStatus.OK,
                            req.method().equals(HttpMethod.HEAD) ? null : Files.readAllBytes(p), p.getFileName().toString()));
                }
            }
        } catch (IOException ex) {
            com.gmt2001.Console.debug.println("500 " + req.method().asciiName() + ": " + qsd.path());
            com.gmt2001.Console.debug.printStackTrace(ex);
            HttpServerPageHandler.sendHttpResponse(ctx, req, HttpServerPageHandler.prepareHttpResponse(HttpResponseStatus.INTERNAL_SERVER_ERROR));
        }
    }

    /**
     * Confirms to an API client that the bot is reachable and that its credentials are valid, without any side effects
     *
     * Requests with invalid credentials have already been rejected with {@code 401 Unauthorized} by the {@link HttpAuthenticationHandler}
     *
     * @param ctx The {@link ChannelHandlerContext} of the session
     * @param req The {@link FullHttpRequest} containing the request
     * @param qsd The {@link QueryStringDecoder} for the request URI
     */
    private void handleAuthCheck(ChannelHandlerContext ctx, FullHttpRequest req, QueryStringDecoder qsd) {
        if (!req.method().equals(HttpMethod.GET) && !req.method().equals(HttpMethod.HEAD)) {
            com.gmt2001.Console.debug.println("405 " + req.method().asciiName() + ": " + qsd.path());
            HttpServerPageHandler.sendHttpResponse(ctx, req, HttpServerPageHandler.prepareHttpResponse(HttpResponseStatus.METHOD_NOT_ALLOWED));
            return;
        }

        com.gmt2001.Console.debug.println("200 " + req.method().asciiName() + ": " + qsd.path());
        HttpServerPageHandler.sendHttpResponse(ctx, req, HttpServerPageHandler.prepareHttpResponse(HttpResponseStatus.OK, "PBok"));
    }

    private void handleDbQuery(ChannelHandlerContext ctx, FullHttpRequest req, QueryStringDecoder qsd) {
        JSONStringer jsonObject = new JSONStringer();

        if (!qsd.parameters().containsKey("table") || qsd.parameters().get("table").isEmpty() || qsd.parameters().get("table").get(0).isBlank()) {
            jsonObject.object().key("error").value("table not provided").endObject();
            HttpServerPageHandler.sendHttpResponse(ctx, req, HttpServerPageHandler.prepareHttpResponse(HttpResponseStatus.BAD_REQUEST, jsonObject.toString().getBytes(Charset.forName("UTF-8")), "json"));
            return;
        }

        String dbTable = qsd.parameters().get("table").get(0);
        String dbSection = "";

        if (Arrays.stream(BLOCKED_DB_QUERY_TABLES).anyMatch(t -> t.equalsIgnoreCase(dbTable))) {
            jsonObject.object().key("error").value("table not allowed").endObject();
            HttpServerPageHandler.sendHttpResponse(ctx, req, HttpServerPageHandler.prepareHttpResponse(HttpResponseStatus.BAD_REQUEST, jsonObject.toString().getBytes(Charset.forName("UTF-8")), "json"));
            return;
        }

        if (qsd.parameters().containsKey("section") && !qsd.parameters().get("section").isEmpty() && !qsd.parameters().get("section").get(0).isBlank()) {
            dbSection = qsd.parameters().get("section").get(0);
        }

        if (qsd.parameters().containsKey("tableExists")) {
            jsonObject.object().key("table");
            jsonObject.object();
            jsonObject.key("table_name").value(dbTable);
            jsonObject.key("exists").value(PhantomBot.instance().getDataStore().FileExists(dbTable));
            jsonObject.endObject();
            jsonObject.endObject();

            HttpServerPageHandler.sendHttpResponse(ctx, req, HttpServerPageHandler.prepareHttpResponse(HttpResponseStatus.OK, jsonObject.toString().getBytes(Charset.forName("UTF-8")), "json"));
        } else if (!PhantomBot.instance().getDataStore().FileExists(dbTable)) {
            jsonObject.object().key("error").value("table does not exist").endObject();
            HttpServerPageHandler.sendHttpResponse(ctx, req, HttpServerPageHandler.prepareHttpResponse(HttpResponseStatus.BAD_REQUEST, jsonObject.toString().getBytes(Charset.forName("UTF-8")), "json"));
        } else if (qsd.parameters().containsKey("keyExists")) {
            if (qsd.parameters().get("keyExists").isEmpty() || qsd.parameters().get("keyExists").get(0).isBlank()) {
                jsonObject.object().key("error").value("key not provided").endObject();
                HttpServerPageHandler.sendHttpResponse(ctx, req, HttpServerPageHandler.prepareHttpResponse(HttpResponseStatus.BAD_REQUEST, jsonObject.toString().getBytes(Charset.forName("UTF-8")), "json"));
            } else {
                jsonObject.object().key("table");
                jsonObject.object();
                jsonObject.key("table_name").value(dbTable);
                jsonObject.key("key").value(qsd.parameters().get("keyExists").get(0));
                jsonObject.key("keyExists").value(PhantomBot.instance().getDataStore().HasKey(dbTable, dbSection, qsd.parameters().get("keyExists").get(0)));
                jsonObject.endObject();
                jsonObject.endObject();

                HttpServerPageHandler.sendHttpResponse(ctx, req, HttpServerPageHandler.prepareHttpResponse(HttpResponseStatus.OK, jsonObject.toString().getBytes(Charset.forName("UTF-8")), "json"));
            }
        } else if (qsd.parameters().containsKey("getData")) {
            if (qsd.parameters().get("getData").isEmpty() || qsd.parameters().get("getData").get(0).isBlank()) {
                jsonObject.object().key("error").value("key not provided").endObject();
                HttpServerPageHandler.sendHttpResponse(ctx, req, HttpServerPageHandler.prepareHttpResponse(HttpResponseStatus.BAD_REQUEST, jsonObject.toString().getBytes(Charset.forName("UTF-8")), "json"));
            } else {
                jsonObject.object().key("table");
                jsonObject.object();
                jsonObject.key("table_name").value(dbTable);
                jsonObject.key("key").value(qsd.parameters().get("getData").get(0));
                jsonObject.key("value").value(PhantomBot.instance().getDataStore().GetString(dbTable, dbSection, qsd.parameters().get("getData").get(0)));
                jsonObject.endObject();
                jsonObject.endObject();

                HttpServerPageHandler.sendHttpResponse(ctx, req, HttpServerPageHandler.prepareHttpResponse(HttpResponseStatus.OK, jsonObject.toString().getBytes(Charset.forName("UTF-8")), "json"));
            }
        } else if (qsd.parameters().containsKey("getKeys")) {
            jsonObject.object();
            jsonObject.key("table");
            jsonObject.object();
            jsonObject.key("table_name").value(dbTable);
            jsonObject.key("keylist").array();

            String[] dbKeys = PhantomBot.instance().getDataStore().GetKeyList(dbTable, dbSection);

            for (String dbKey : dbKeys) {
                jsonObject.object();
                jsonObject.key("key").value(dbKey);
                jsonObject.endObject();
            }
            jsonObject.endArray();
            jsonObject.endObject();
            jsonObject.endObject();

            HttpServerPageHandler.sendHttpResponse(ctx, req, HttpServerPageHandler.prepareHttpResponse(HttpResponseStatus.OK, jsonObject.toString().getBytes(Charset.forName("UTF-8")), "json"));
        } else if (qsd.parameters().containsKey("getAllRows")) {
            jsonObject.object();
            jsonObject.key("table");
            jsonObject.object();
            jsonObject.key("table_name").value(dbTable);
            jsonObject.key("results").array();

            String[] dbKeys = PhantomBot.instance().getDataStore().GetKeyList(dbTable, dbSection);

            for (String dbKey : dbKeys) {
                jsonObject.object();
                jsonObject.key("key").value(dbKey);
                jsonObject.key("value").value(PhantomBot.instance().getDataStore().GetString(dbTable, dbSection, dbKey));
                jsonObject.endObject();
            }
            jsonObject.endArray();
            jsonObject.endObject();
            jsonObject.endObject();

            HttpServerPageHandler.sendHttpResponse(ctx, req, HttpServerPageHandler.prepareHttpResponse(HttpResponseStatus.OK, jsonObject.toString().getBytes(Charset.forName("UTF-8")), "json"));
        } else if (qsd.parameters().containsKey("getSortedRows")) {
            jsonObject.object();
            jsonObject.key("table");
            jsonObject.object();
            jsonObject.key("table_name").value(dbTable);
            jsonObject.key("results").array();
            String sortOrder = "DESC";
            String sortLimit = String.valueOf(Integer.MAX_VALUE);
            String sortOffset = "0";

            if (qsd.parameters().containsKey("order") && !qsd.parameters().get("order").isEmpty() && !qsd.parameters().get("order").get(0).isBlank()
                    && qsd.parameters().get("order").get(0).equalsIgnoreCase("ASC")) {
                sortOrder = "ASC";
            }

            if (qsd.parameters().containsKey("limit") && !qsd.parameters().get("limit").isEmpty() && !qsd.parameters().get("limit").get(0).isBlank()) {
                sortLimit = qsd.parameters().get("limit").get(0);
            }

            if (qsd.parameters().containsKey("offset") && !qsd.parameters().get("offset").isEmpty() && !qsd.parameters().get("offset").get(0).isBlank()) {
                sortOffset = qsd.parameters().get("offset").get(0);
            }

            String[] dbKeys = PhantomBot.instance().getDataStore().GetKeysByOrder(dbTable, dbSection, sortOrder, sortLimit, sortOffset);

            for (String dbKey : dbKeys) {
                jsonObject.object();
                jsonObject.key("key").value(dbKey);
                jsonObject.key("value").value(PhantomBot.instance().getDataStore().GetString(dbTable, dbSection, dbKey));
                jsonObject.endObject();
            }
            jsonObject.endArray();
            jsonObject.endObject();
            jsonObject.endObject();

            HttpServerPageHandler.sendHttpResponse(ctx, req, HttpServerPageHandler.prepareHttpResponse(HttpResponseStatus.OK, jsonObject.toString().getBytes(Charset.forName("UTF-8")), "json"));
        } else if (qsd.parameters().containsKey("getSortedRowsByValue")) {
            jsonObject.object();
            jsonObject.key("table");
            jsonObject.object();
            jsonObject.key("table_name").value(dbTable);
            jsonObject.key("results").array();
            String sortOrder = "DESC";
            String sortLimit = String.valueOf(Integer.MAX_VALUE);
            String sortOffset = "0";

            if (qsd.parameters().containsKey("order") && !qsd.parameters().get("order").isEmpty() && !qsd.parameters().get("order").get(0).isBlank()
                    && qsd.parameters().get("order").get(0).equalsIgnoreCase("ASC")) {
                sortOrder = "ASC";
            }

            if (qsd.parameters().containsKey("limit") && !qsd.parameters().get("limit").isEmpty() && !qsd.parameters().get("limit").get(0).isBlank()) {
                sortLimit = qsd.parameters().get("limit").get(0);
            }

            if (qsd.parameters().containsKey("offset") && !qsd.parameters().get("offset").isEmpty() && !qsd.parameters().get("offset").get(0).isBlank()) {
                sortOffset = qsd.parameters().get("offset").get(0);
            }

            String[] dbKeys = PhantomBot.instance().getDataStore().GetKeysByOrderValue(dbTable, dbSection, sortOrder, sortLimit, sortOffset);

            for (String dbKey : dbKeys) {
                jsonObject.object();
                jsonObject.key("key").value(dbKey);
                jsonObject.key("value").value(PhantomBot.instance().getDataStore().GetString(dbTable, dbSection, dbKey));
                jsonObject.endObject();
            }
            jsonObject.endArray();
            jsonObject.endObject();
            jsonObject.endObject();

            HttpServerPageHandler.sendHttpResponse(ctx, req, HttpServerPageHandler.prepareHttpResponse(HttpResponseStatus.OK, jsonObject.toString().getBytes(Charset.forName("UTF-8")), "json"));
        } else {
            jsonObject.object().key("error").value("malformed request").endObject();
            HttpServerPageHandler.sendHttpResponse(ctx, req, HttpServerPageHandler.prepareHttpResponse(HttpResponseStatus.BAD_REQUEST, jsonObject.toString().getBytes(Charset.forName("UTF-8")), "json"));
        }
    }

    private void handleGames(ChannelHandlerContext ctx, FullHttpRequest req, QueryStringDecoder qsd) {
        if (!qsd.parameters().containsKey("search") || qsd.parameters().get("search").isEmpty() || qsd.parameters().get("search").get(0).isBlank()) {
            HttpServerPageHandler.sendHttpResponse(ctx, req, HttpServerPageHandler.prepareHttpResponse(HttpResponseStatus.OK, "[]".getBytes(Charset.forName("UTF-8")), "json"));
            return;
        }

        try {
            String data = Files.readString(Paths.get("./web/panel/js/utils/gamesList.txt"));
            String search = qsd.parameters().get("search").get(0).toLowerCase();

            JSONStringer stringer = new JSONStringer();
            stringer.array();

            for (String g : data.split("\n")) {
                if (g.toLowerCase().startsWith(search)) {
                    stringer.object().key("game").value(g.replace("\r", "")).endObject();
                }
            }

            stringer.endArray();
            HttpServerPageHandler.sendHttpResponse(ctx, req, HttpServerPageHandler.prepareHttpResponse(HttpResponseStatus.OK, stringer.toString().getBytes(Charset.forName("UTF-8")), "json"));
        } catch (IOException ex) {
            com.gmt2001.Console.debug.println("500");
            com.gmt2001.Console.debug.printStackTrace(ex);
            HttpServerPageHandler.sendHttpResponse(ctx, req, HttpServerPageHandler.prepareHttpResponse(HttpResponseStatus.INTERNAL_SERVER_ERROR));
        }
    }

    private void handleIniStore(ChannelHandlerContext ctx, FullHttpRequest req, QueryStringDecoder qsd) {
        String iniStore = qsd.path().substring(10);
        iniStore = iniStore.replace(".ini", "");

        String[] sections = PhantomBot.instance().getDataStore().GetCategoryList(iniStore);
        String outputString = "";

        for (String section : sections) {
            if (section != null && !section.equals("")) {
                outputString += "\r\n\r\n[" + section + "]";
            }

            String[] keys = PhantomBot.instance().getDataStore().GetKeyList(iniStore, section);

            for (String key : keys) {
                String value = PhantomBot.instance().getDataStore().GetString(iniStore, section, key);
                outputString += "\r\n" + key + "=" + value;
            }
        }

        HttpServerPageHandler.sendHttpResponse(ctx, req, HttpServerPageHandler.prepareHttpResponse(HttpResponseStatus.OK, outputString.getBytes(Charset.forName("UTF-8")), "plain"));
    }

    private void handleLang(ChannelHandlerContext ctx, FullHttpRequest req) {
        if (req.headers().contains("lang-path")) {
            com.gmt2001.Console.debug.println("200" + req.method().asciiName() + ": lang " + req.headers().get("lang-path"));
            HttpServerPageHandler.sendHttpResponse(ctx, req, HttpServerPageHandler.prepareHttpResponse(HttpResponseStatus.OK, LangFileUpdater.getCustomLang(req.headers().get("lang-path")).getBytes(Charset.forName("UTF-8")), "plain"));
        } else {
            com.gmt2001.Console.debug.println("200" + req.method().asciiName() + ": get-lang");
            HttpServerPageHandler.sendHttpResponse(ctx, req, HttpServerPageHandler.prepareHttpResponse(HttpResponseStatus.OK, String.join("\n", LangFileUpdater.getLangFiles()).getBytes(Charset.forName("UTF-8")), "plain"));
        }
    }

    /**
     * Sends a chat message as the bot, or runs a command if the message starts with {@code !}
     *
     * The parameters can be sent as headers, or as a JSON object in the request body. The body takes priority
     * <ul>
     * <li>{@code user} - The user to run the command as</li>
     * <li>{@code message} - The message or command. A message starting with {@code \!} is sent to chat with the backslash removed</li>
     * <li>{@code result} - Optional. If {@code true}, the outcome is returned as JSON, instead of replying {@code event posted} without waiting to
     * see if the command was accepted</li>
     * </ul>
     *
     * When {@code result} is {@code true}, the reply is {@code 200 OK} with the following JSON object
     * <ul>
     * <li>{@code status} - {@code queued} for a chat message, which does not confirm that it was delivered; otherwise, the lowercase name of a
     * {@link CommandResult.Status}</li>
     * <li>{@code command} - The command the status applies to. If an alias was sent, this is the command that the alias resolved to. Not present for a
     * chat message</li>
     * <li>{@code retryAfter} - The remaining cooldown, in seconds. Only present when the status is {@code cooldown}</li>
     * </ul>
     *
     * @param ctx The {@link ChannelHandlerContext} of the session
     * @param req The {@link FullHttpRequest} containing the request
     */
    private void putIrc(ChannelHandlerContext ctx, FullHttpRequest req) {
        String user = req.headers().get("user");
        String msg = req.headers().get("message");
        boolean wantsResult = "true".equalsIgnoreCase(req.headers().get("result"));
        String body = req.content().toString(Charset.forName("UTF-8"));
        if (body.length() > 0 && body.startsWith("{") && body.endsWith("}")) {
            try {
                JSONObject jso = new JSONObject(body);
                if (jso.has("user")) {
                    user = jso.getString("user");
                }
                if (jso.has("message")) {
                    msg = jso.getString("message");
                }
                wantsResult = jso.optBoolean("result", wantsResult);
            } catch (JSONException ex) {
                com.gmt2001.Console.err.logStackTrace(ex);
            }
        }

        if (user == null || msg == null || user.isBlank() || msg.isBlank()) {
            HttpServerPageHandler.sendHttpResponse(ctx, req, HttpServerPageHandler.prepareHttpResponse(HttpResponseStatus.BAD_REQUEST));
            return;
        }

        if (msg.charAt(0) == '!') {
            CommandEvent event = PhantomBot.instance().handleCommand(user, msg.substring(1));

            if (wantsResult) {
                sendCommandResult(ctx, req, event);
                return;
            }
        } else if (PhantomBot.instance().getSession() != null) {
            if (msg.startsWith("\\!")) {
                msg = msg.substring(1);
            }
            PhantomBot.instance().getSession().say(msg);
        } else {
            HttpServerPageHandler.sendHttpResponse(ctx, req, HttpServerPageHandler.prepareHttpResponse(HttpResponseStatus.SERVICE_UNAVAILABLE));
            return;
        }

        com.gmt2001.Console.debug.println("200" + req.method().asciiName() + ": irc " + user + " -> " + msg);

        if (wantsResult) {
            HttpServerPageHandler.sendHttpResponse(ctx, req, HttpServerPageHandler.prepareHttpResponse(HttpResponseStatus.OK, new JSONObject().put("status", "queued").toString(), "json"));
            return;
        }

        HttpServerPageHandler.sendHttpResponse(ctx, req, HttpServerPageHandler.prepareHttpResponse(HttpResponseStatus.OK, "event posted".getBytes(Charset.forName("UTF-8")), "plain"));
    }

    /**
     * Replies with the outcome of a command, once it is known. Does not block, but holds back any other requests on the same connection until the
     * reply has been sent, since HTTP requires responses to be in the same order as the requests
     *
     * @param ctx The {@link ChannelHandlerContext} of the session
     * @param req The {@link FullHttpRequest} containing the request
     * @param event The {@link CommandEvent} to reply with the outcome of
     */
    private void sendCommandResult(ChannelHandlerContext ctx, FullHttpRequest req, CommandEvent event) {
        CommandResult pending = new CommandResult(CommandResult.Status.PENDING, event.getCommand(), 0);

        HttpRequestHoldHandler.hold(ctx.channel());
        event.resultMono().timeout(COMMAND_RESULT_TIMEOUT, Mono.just(pending)).subscribe(result -> {
            try {
                JSONObject jso = new JSONObject();
                jso.put("status", result.status().name().toLowerCase(Locale.ROOT));
                jso.put("command", result.command());

                if (result.status() == CommandResult.Status.COOLDOWN) {
                    jso.put("retryAfter", result.retryAfter());
                }

                com.gmt2001.Console.debug.println("200 " + req.method().asciiName() + ": irc " + event.getSender() + " -> !" + event.getCommand() + " = " + jso.toString());
                HttpServerPageHandler.sendHttpResponse(ctx, req, HttpServerPageHandler.prepareHttpResponse(HttpResponseStatus.OK, jso.toString(), "json"));
            } finally {
                HttpRequestHoldHandler.release(ctx.channel());
            }
        }, com.gmt2001.Console.err::printStackTrace);
    }

    private void putLang(ChannelHandlerContext ctx, FullHttpRequest req) {
        JSONStringer jso = new JSONStringer();
        LangFileUpdater.updateCustomLang(req.content().toString(Charset.forName("UTF-8")), req.headers().get("lang-path"), jso);

        JSONObject j;
        try {
            j = new JSONObject(jso.toString());
        } catch (JSONException ex) {
            com.gmt2001.Console.debug.println("500" + req.method().asciiName() + ": lang " + req.headers().get("lang-path"));
            HttpServerPageHandler.sendHttpResponse(ctx, req, HttpServerPageHandler.prepareHttpResponse(HttpResponseStatus.INTERNAL_SERVER_ERROR, "Unable to Check Success.".getBytes(Charset.forName("UTF-8")), "plain"));
            com.gmt2001.Console.err.logStackTrace(ex);
            return;
        }
        if (j.getBoolean("success")) {
            com.gmt2001.Console.debug.println("200" + req.method().asciiName() + ": lang " + req.headers().get("lang-path"));
            HttpServerPageHandler.sendHttpResponse(ctx, req, HttpServerPageHandler.prepareHttpResponse(HttpResponseStatus.OK, "File Updated.".getBytes(Charset.forName("UTF-8")), "plain"));
        } else {
            com.gmt2001.Console.debug.println("500" + req.method().asciiName() + ": lang " + req.headers().get("lang-path"));
            HttpServerPageHandler.sendHttpResponse(ctx, req, HttpServerPageHandler.prepareHttpResponse(HttpResponseStatus.INTERNAL_SERVER_ERROR, j.getJSONArray("errors").getJSONObject(0).getString("detail").getBytes(Charset.forName("UTF-8")), "plain"));
        }
    }

    @Override
    public int hashCode() {
        return Objects.hash(authHandler);
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj)
            return true;
        if (obj == null)
            return false;
        if (getClass() != obj.getClass())
            return false;
        HTTPAuthenticatedHandler other = (HTTPAuthenticatedHandler) obj;
        return Objects.equals(authHandler, other.authHandler);
    }

}
