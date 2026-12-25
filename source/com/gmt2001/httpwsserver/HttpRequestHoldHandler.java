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
package com.gmt2001.httpwsserver;

import java.util.ArrayDeque;
import java.util.Queue;

import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.util.ReferenceCountUtil;

/**
 * Allows a {@link HttpRequestHandler} to respond to a request later, without blocking
 *
 * HTTP requires responses to be sent in the same order as the requests. While a connection is on hold, any other requests that the client has
 * pipelined on it are queued. Other connections are not affected
 */
public final class HttpRequestHoldHandler extends ChannelInboundHandlerAdapter {

    private final Queue<Object> queue = new ArrayDeque<>();
    private boolean held = false;

    HttpRequestHoldHandler() {
        super();
    }

    /**
     * Holds back further requests on the connection until {@link #release(Channel)} is called. Must be called from
     * {@link HttpRequestHandler#handleRequest(ChannelHandlerContext, io.netty.handler.codec.http.FullHttpRequest)}, on the thread that called it
     *
     * @param ch The {@link Channel} of the connection
     */
    public static void hold(Channel ch) {
        ch.pipeline().get(HttpRequestHoldHandler.class).held = true;
        ch.config().setAutoRead(false);
    }

    /**
     * Continues with the next request on the connection. Can be called from any thread, after the response has been sent
     *
     * @param ch The {@link Channel} of the connection
     */
    public static void release(Channel ch) {
        // The handler is removed from the pipeline if the connection has closed
        ChannelHandlerContext ctx = ch.pipeline().context(HttpRequestHoldHandler.class);

        if (ctx != null) {
            // Runs after the response has been written, since that is also done by the event loop
            ch.eventLoop().execute(() -> ((HttpRequestHoldHandler) ctx.handler()).next(ctx));
        }
    }

    private void next(ChannelHandlerContext ctx) {
        this.held = false;

        // The next request may put the connection on hold again
        while (!this.held && !this.queue.isEmpty()) {
            ctx.fireChannelRead(this.queue.poll());
        }

        if (!this.held) {
            ctx.channel().config().setAutoRead(true);
        }
    }

    @Override
    public void channelRead(ChannelHandlerContext ctx, Object msg) throws Exception {
        if (this.held) {
            this.queue.add(msg);
        } else {
            ctx.fireChannelRead(msg);
        }
    }

    @Override
    public void handlerRemoved(ChannelHandlerContext ctx) throws Exception {
        while (!this.queue.isEmpty()) {
            ReferenceCountUtil.release(this.queue.poll());
        }
    }
}
