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
package com.gmt2001.twitch.eventsub.subscriptions.channel.shoutout;

import java.time.ZonedDateTime;
import java.util.Map;

import com.gmt2001.twitch.eventsub.EventSub;
import com.gmt2001.twitch.eventsub.EventSubInternalNotificationEvent;
import com.gmt2001.twitch.eventsub.EventSubSubscription;
import com.gmt2001.twitch.eventsub.EventSubSubscriptionType;

import tv.phantombot.event.EventBus;
import tv.phantombot.event.eventsub.channel.shoutout.EventSubShoutoutCreateEvent;

/**
 * A shoutout is created targetting another channel.
 *
 * @author gmt2001
 */
public final class ShoutoutCreate extends EventSubSubscriptionType {

    public static final String TYPE = "channel.shoutout.create";
    public static final String VERSION = "1";
    private String broadcaster_user_id;
    private String broadcaster_user_login;
    private String broadcaster_user_name;
    private String moderator_user_id;
    private String moderator_user_login;
    private String moderator_user_name;
    private String to_broadcaster_user_id;
    private String to_broadcaster_user_login;
    private String to_broadcaster_user_name;
    private int viewer_count;
    private String sStarted_at;
    private ZonedDateTime started_at;
    private String sCooldown_ends_at;
    private ZonedDateTime cooldown_ends_at;
    private String sTarget_cooldown_ends_at;
    private ZonedDateTime target_cooldown_ends_at;

    /**
     * Only used by EventSub for handler registration
     */
    public ShoutoutCreate() {
        super();
        this.subscribe();
    }

    /**
     * Used by {@link onEventSubInternalNotificationEvent} to construct an object from an incoming notification
     *
     * @param e The event
     */
    public ShoutoutCreate(EventSubInternalNotificationEvent e) {
        super(e.subscription(), e.messageId(), e.messageTimestamp());
        this.broadcaster_user_id = e.event().getString("broadcaster_user_id");
        this.broadcaster_user_login = e.event().getString("broadcaster_user_login");
        this.broadcaster_user_name = e.event().getString("broadcaster_user_name");
        this.moderator_user_id = e.event().getString("moderator_user_id");
        this.moderator_user_login = e.event().getString("moderator_user_login");
        this.moderator_user_name = e.event().getString("moderator_user_name");
        this.to_broadcaster_user_id = e.event().getString("to_broadcaster_user_id");
        this.to_broadcaster_user_login = e.event().getString("to_broadcaster_user_login");
        this.to_broadcaster_user_name = e.event().getString("to_broadcaster_user_name");
        this.viewer_count = e.event().getInt("viewer_count");
        this.sStarted_at = e.event().getString("started_at");
        this.started_at = EventSub.parseDate(this.sStarted_at);
        this.sCooldown_ends_at = e.event().getString("cooldown_ends_at");
        this.cooldown_ends_at = EventSub.parseDate(this.sCooldown_ends_at);
        this.sTarget_cooldown_ends_at = e.event().getString("target_cooldown_ends_at");
        this.target_cooldown_ends_at = EventSub.parseDate(this.sTarget_cooldown_ends_at);
    }

    /**
     * Constructor
     *
     * @param broadcaster_user_id The user id of the broadcaster
     */
    public ShoutoutCreate(String broadcaster_user_id) {
        this(broadcaster_user_id, EventSub.moderatorUserId());
    }

    /**
     * Constructor
     *
     * @param broadcaster_user_id The user id of the broadcaster
     * @param moderator_user_id The ID of the moderator of the channel you want to get notifications for. If you have authorization from the broadcaster rather than a moderator, specify the broadcaster's user ID here
     */
    public ShoutoutCreate(String broadcaster_user_id, String moderator_user_id) {
        super();
        this.broadcaster_user_id = broadcaster_user_id;
        this.moderator_user_id = moderator_user_id;
    }

    @Override
    protected EventSubSubscription proposeSubscription() {
        return this.proposeSubscriptionInternal(ShoutoutCreate.TYPE, ShoutoutCreate.VERSION,
            Map.of("broadcaster_user_id", this.broadcaster_user_id, "moderator_user_id", this.moderator_user_id));
    }

    @Override
    protected void validateParameters() throws IllegalArgumentException {
        if (this.broadcaster_user_id == null || this.broadcaster_user_id.isBlank() || !this.broadcaster_user_id.matches("[0-9]+")
                || this.broadcaster_user_id.startsWith("-") || this.broadcaster_user_id.startsWith("0")) {
            throw new IllegalArgumentException("broadcaster_user_id must be a valid id");
        }
        if (this.moderator_user_id == null || this.moderator_user_id.isBlank() || !this.moderator_user_id.matches("[0-9]+")
                || this.moderator_user_id.startsWith("-") || this.moderator_user_id.startsWith("0")) {
            throw new IllegalArgumentException("moderator_user_id must be a valid id");
        }
    }

    @Override
    protected void onEventSubInternalNotificationEvent(EventSubInternalNotificationEvent e) {
        try {
            if (e.subscription().type().equals(ShoutoutCreate.TYPE)) {
                EventSub.debug(ShoutoutCreate.TYPE);
                EventBus.instance().postAsync(new EventSubShoutoutCreateEvent(new ShoutoutCreate(e)));
            }
        } catch (Exception ex) {
            com.gmt2001.Console.err.printStackTrace(ex);
        }
    }

    @Override
    protected boolean isMatch(EventSubSubscription subscription) {
        return subscription.type().equals(ShoutoutCreate.TYPE)
            && subscription.condition().get("broadcaster_user_id").equals(this.broadcaster_user_id)
            && subscription.condition().get("moderator_user_id").equals(this.moderator_user_id);
    }

    /**
     * The broadcaster's user ID.
     *
     * @return
     */
    public String broadcasterUserId() {
        return this.broadcaster_user_id;
    }

    /**
     * The broadcaster's user login.
     *
     * @return
     */
    public String broadcasterUserLogin() {
        return this.broadcaster_user_login;
    }

    /**
     * The broadcaster's user display name.
     *
     * @return
     */
    public String broadcasterUserName() {
        return this.broadcaster_user_name;
    }

    /**
     * The target broadcaster's user ID.
     *
     * @return
     */
    public String toBroadcasterUserId() {
        return this.to_broadcaster_user_id;
    }

    /**
     * The target broadcaster's user login.
     *
     * @return
     */
    public String toBroadcasterUserLogin() {
        return this.to_broadcaster_user_login;
    }

    /**
     * The target broadcaster's user display name.
     *
     * @return
     */
    public String toBroadcasterUserName() {
        return this.to_broadcaster_user_name;
    }

    /**
     * The triggering moderator's user ID.
     * 
     * @return
     */
    public String moderatorUserId() {
        return this.moderator_user_id;
    }

    /**
     * The triggering moderator's user login.
     * 
     * @return
     */
    public String moderatorUserLogin() {
        return this.moderator_user_login;
    }

    /**
     * The triggering moderator's user display name.
     * 
     * @return
     */
    public String moderatorUserName() {
        return this.moderator_user_name;
    }

    /**
     * The number of viewers in the broadcaster's channel at the time of the shoutout.
     *
     * @return
     */
    public int viewerCount() {
        return this.viewer_count;
    }

    /**
     * The timestamp of when the shoutout occurred as a string.
     *
     * @return
     */
    public String startedAtString() {
        return this.sStarted_at;
    }

    /**
     * The timestamp of when the shoutout occurred.
     *
     * @return
     */
    public ZonedDateTime startedAt() {
        return this.started_at;
    }

    /**
     * The timestamp of when the cooldown before another shoutout can be sent ends as a string.
     *
     * @return
     */
    public String cooldownEndsAtString() {
        return this.sCooldown_ends_at;
    }

    /**
     * The timestamp of when the cooldown before another shoutout can be sent ends.
     *
     * @return
     */
    public ZonedDateTime cooldownEndsAt() {
        return this.cooldown_ends_at;
    }

    /**
     * The timestamp of when the cooldown before another shoutout can be sent to the target broadcaster ends as a string.
     *
     * @return
     */
    public String targetCooldownEndsAtString() {
        return this.sTarget_cooldown_ends_at;
    }

    /**
     * The timestamp of when the cooldown before another shoutout can be sent to the target broadcaster ends.
     *
     * @return
     */
    public ZonedDateTime targetCooldownEndsAt() {
        return this.target_cooldown_ends_at;
    }
}
