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
import com.gmt2001.httpwsserver.HttpServerPageHandler;
import com.gmt2001.httpwsserver.auth.HttpAuthenticationHandler;
import com.gmt2001.httpwsserver.auth.HttpBasicAuthenticationHandler;
import com.gmt2001.httpwsserver.auth.HttpNoAuthenticationHandler;
import com.mcawful.PanelPasskeyHandler;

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
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.Set;

import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONStringer;
import tv.phantombot.CaselessProperties;
import tv.phantombot.CaselessProperties.Transaction;
import tv.phantombot.PhantomBot;
import tv.phantombot.panel.PanelUser.PanelUserHandler;

/**
 *
 * @author gmt2001
 */
public class HttpSetupHandler implements HttpRequestHandler {

    private HttpAuthenticationHandler authHandler;
    private static final int TOKENLEN = 20;
    private static final Set<String> SECRET_PROPERTIES = Set.of(
            "oauth", "apioauth", "appoauth", "apptoken",
            "refresh", "apirefresh",
            "webauth", "webauthro", "ytauth", "ytauthro",
            "panelpassword", "clientsecret", "discord_token", "youtubekey",
            "httpspassword", "mysqlpass",
            "streamlabskey", "twitchalertskey", "streamelementsjwt", "tipeeestreamkey",
            "bluesky_apppassword"
    );
    private HttpAuthenticationHandler authHandlerToken;
    private String token;
    private Instant tokenExpires = Instant.now();

    public HttpSetupHandler() {
        this.authHandler = new HttpBasicAuthenticationHandler("PhantomBot Web OAuth", CaselessProperties.instance().getProperty("paneluser", "panel"),
                PanelUserHandler.getConfigPanelPassword(), "/panel/login/");
        this.token = PhantomBot.generateRandomString(TOKENLEN);
        this.authHandlerToken = new HttpBasicAuthenticationHandler("PhantomBot Web OAuth", "Token", this.token, "/panel/login/?message=A+login+for+the+Setup+page+is+available+in+the+console");
    }

    @Override
    public HttpRequestHandler register() {
        HttpServerPageHandler.registerHttpHandler("/setup", this);
        return this;
    }

    public void updateAuth() {
        this.authHandler = new HttpBasicAuthenticationHandler("PhantomBot Web Panel", CaselessProperties.instance().getProperty("paneluser", "panel"),
                PanelUserHandler.getConfigPanelPassword(), "/panel/login/");
    }

    @Override
    public HttpAuthenticationHandler getAuthHandler() {
        return HttpNoAuthenticationHandler.instance();
    }

    /**
     * @botproperty allowpanelusertosetup - If `true`, the panel login can access the setup page; else only the random token. Default `true`
     * @botpropertycatsort allowpanelusertosetup 20 10 Admin
     */
    @Override
    public void handleRequest(ChannelHandlerContext ctx, FullHttpRequest req) {
        // A passkey sign-in of the main login counts as its panel login
        boolean isPanelLogin = this.authHandler.isAuthorized(ctx, req) || PanelPasskeyHandler.isMainLoginSession(req.headers());

        if ((!CaselessProperties.instance().getPropertyAsBoolean("allowpanelusertosetup", true) || !isPanelLogin)
                && (!this.authHandlerToken.checkAuthorization(ctx, req) || Instant.now().isAfter(tokenExpires))) {
            String extra = "";
            if (isPanelLogin) {
                extra = "The+panel+login+is+disabled+for+the+Setup+page%0A";
            }
            this.token = PhantomBot.generateRandomString(TOKENLEN);
            this.tokenExpires = Instant.now().plus(15, ChronoUnit.MINUTES);
            this.authHandlerToken = new HttpBasicAuthenticationHandler("PhantomBot Web OAuth", "Token", this.token, "/panel/login/?message=" + extra + "A+login+for+the+Setup+page+is+available+in+the+console");

            com.gmt2001.Console.out.println();
            com.gmt2001.Console.out.println("User for Setup Login: Token");
            com.gmt2001.Console.out.println("Password for Setup Login: " + this.token);
            com.gmt2001.Console.out.println("This temporary login will expire in 15 minutes.");
            com.gmt2001.Console.out.println();
            return;
        }

        QueryStringDecoder qsd = new QueryStringDecoder(req.uri());

        try {
            String path = qsd.path();

            if (path.endsWith("/currentProperties.json")) {
                this.currentProperties(ctx, req);
                return;
            }

            if (!req.method().equals(HttpMethod.GET)) {
                com.gmt2001.Console.debug.println("405 " + req.method().asciiName() + ": " + qsd.path());
                HttpServerPageHandler.sendHttpResponse(ctx, req, HttpServerPageHandler.prepareHttpResponse(HttpResponseStatus.METHOD_NOT_ALLOWED));
                return;
            }

            Path p = Paths.get("./web/", path);

            if (path.endsWith("/") || Files.isDirectory(p)) {
                path = path + "/index.html";
                p = Paths.get("./web/", path);
            }

            if (!PathValidator.isValidPathWebAuth(p.toString()) || !PathValidator.isPathUnderExecutionOrDockerWeb(p.toAbsolutePath().normalize())) {
                com.gmt2001.Console.debug.println("403 " + req.method().asciiName() + ": " + p.toString());
                HttpServerPageHandler.sendHttpResponse(ctx, req, HttpServerPageHandler.prepareHttpResponse(HttpResponseStatus.FORBIDDEN));
                return;
            }

            if (HttpServerPageHandler.checkFilePermissions(ctx, req, p, false)) {
                com.gmt2001.Console.debug.println("200 " + req.method().asciiName() + ": " + p.toString() + " (" + p.getFileName().toString() + " = "
                        + HttpServerPageHandler.detectContentType(p.getFileName().toString()) + ")");
                byte[] data = Files.readAllBytes(p);
                HttpServerPageHandler.sendHttpResponse(ctx, req, HttpServerPageHandler.prepareHttpResponse(HttpResponseStatus.OK, data, p.getFileName().toString()));
            }
        } catch (IOException ex) {
            com.gmt2001.Console.debug.println("500 " + req.method().asciiName() + ": " + qsd.path());
            com.gmt2001.Console.debug.printStackTrace(ex);
            HttpServerPageHandler.sendHttpResponse(ctx, req, HttpServerPageHandler.prepareHttpResponse(HttpResponseStatus.INTERNAL_SERVER_ERROR));
        }
    }

    public boolean checkTokenAuthorization(ChannelHandlerContext ctx, FullHttpRequest req) {
        return this.authHandlerToken.isAuthorized(ctx, req);
    }

    public boolean checkTokenAuthorization(String user, String pass) {
        return this.authHandlerToken.isAuthorized(user, pass);
    }

    static boolean isSecretProperty(String key) {
        if (key == null) {
            return false;
        }
        String lower = key.toLowerCase();
        return SECRET_PROPERTIES.contains(lower)
                || lower.endsWith("password")
                || lower.endsWith("pass")
                || lower.endsWith("secret")
                || lower.endsWith("token")
                || lower.endsWith("oauth")
                || lower.endsWith("refresh")
                || lower.endsWith("jwt");
    }

    static JSONStringer buildCurrentPropertiesJson() {
        JSONStringer js = new JSONStringer();
        js.object().key("code").value(HttpResponseStatus.OK.code()).key("status").value(HttpResponseStatus.OK.reasonPhrase()).key("error").value("");
        js.key("currentProperties").object();
        CaselessProperties.instance().keySet().forEach(k -> {
            String key = (String) k;
            if (!isSecretProperty(key)) {
                js.key(key).value(CaselessProperties.instance().getProperty(key));
            }
        });
        js.endObject().endObject();
        return js;
    }

    public void currentProperties(ChannelHandlerContext ctx, FullHttpRequest req) {
        if (req.method().equals(HttpMethod.GET)) {
            JSONStringer js = buildCurrentPropertiesJson();
            com.gmt2001.Console.debug.println("200 " + req.method().asciiName() + ": currentProperties.json");
            HttpServerPageHandler.sendHttpResponse(ctx, req, HttpServerPageHandler.prepareHttpResponse(HttpResponseStatus.OK, js.toString(), "json"));
        } else if (req.method().equals(HttpMethod.PATCH)) {
            HttpResponseStatus rs = HttpResponseStatus.NO_CONTENT;
            String error = "";

            try {
                Transaction t = CaselessProperties.instance().startTransaction(Transaction.PRIORITY_MAX);
                JSONObject jo = new JSONObject(req.content().toString(Charset.forName("UTF-8")));
                jo.keySet().forEach(k -> t.setProperty(k, jo.isNull(k) ? (String) null : "" + jo.get(k)));
                t.commit();
            } catch (JSONException ex) {
                rs = HttpResponseStatus.BAD_REQUEST;
                error = ex.getMessage();
                com.gmt2001.Console.err.printStackTrace(ex);
            } catch (IllegalStateException ex) {
                rs = HttpResponseStatus.INTERNAL_SERVER_ERROR;
                error = ex.getMessage();
                com.gmt2001.Console.err.printStackTrace(ex);
            }

            JSONStringer js = new JSONStringer();
            js.object().key("code").value(rs.code()).key("status").value(rs.reasonPhrase()).key("error").value(error).endObject();
            com.gmt2001.Console.debug.println(rs.codeAsText() + " " + req.method().asciiName() + ": currentProperties.json");
            HttpServerPageHandler.sendHttpResponse(ctx, req, HttpServerPageHandler.prepareHttpResponse(rs, js.toString(), "json"));
        } else {
            JSONStringer js = new JSONStringer();
            js.object().key("code").value(HttpResponseStatus.METHOD_NOT_ALLOWED.code()).key("status").value(HttpResponseStatus.METHOD_NOT_ALLOWED.reasonPhrase())
                    .key("error").value(req.method().asciiName() + " not allowed").endObject();
            com.gmt2001.Console.debug.println("405");
            HttpServerPageHandler.sendHttpResponse(ctx, req, HttpServerPageHandler.prepareHttpResponse(HttpResponseStatus.METHOD_NOT_ALLOWED, js.toString(), "json"));
        }
    }

    @Override
    public int hashCode() {
        return Objects.hash(authHandler, authHandlerToken, token);
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj)
            return true;
        if (obj == null)
            return false;
        if (getClass() != obj.getClass())
            return false;
        HttpSetupHandler other = (HttpSetupHandler) obj;
        return Objects.equals(authHandler, other.authHandler)
                && Objects.equals(authHandlerToken, other.authHandlerToken) && Objects.equals(token, other.token);
    }
}
