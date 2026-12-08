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

/* global Packages */

/**
 * greetingSystem.js
 */
(function () {
    let autoGreetEnabled = $.getSetIniDbBoolean('greetingSettings', 'autoGreetEnabled', false),
            defaultJoinMessage = $.getSetIniDbString('greetingSettings', 'defaultJoin', '(sender) joined!'),
            greetingCooldown = $.getSetIniDbNumber('greetingSettings', 'cooldown', (6 * 36e5)),
            /* 6 Hours */
            greetingQueue = new Packages.java.util.concurrent.ConcurrentLinkedQueue,
            onJoin = $.getSetIniDbBoolean('greetingSettings', 'onJoin', true),
            userSelfService = $.getSetIniDbBoolean('greetingSettings', 'userSelfService', false),
            allowAlertTags = $.getSetIniDbBoolean('greetingSettings', 'allowAlertTags', false),
            allowFileTags = $.getSetIniDbBoolean('greetingSettings', 'allowFileTags', false);

    function resetGreetingCooldowns() {
        let table = Packages.com.gmt2001.datastore.SectionVariableValueTable.instance("phantombot_greetingCoolDown");

        if (table !== null) {
            $.inidb.dsl().batched(function (c) {
                try {
                    c.dsl().startTransaction().execute();
                } catch (ex) {
                    if (!ex.getMessage().contains("cannot start a transaction within a transaction")) {
                        throw ex;
                    }
                }

                c.dsl().update(table)
                    .set(Packages.java.util.Collections.singletonMap(table.VALUE, '0')).execute();

                c.dsl().commit().execute();
            });
        }
    }

    resetGreetingCooldowns();

    /**
     * @event ircChannelJoin
     * @usestransformers global local twitch noevent
     */
    $.bind('ircChannelJoin', function (event) {
        if ($.isOnline($.channelName) && autoGreetEnabled && onJoin) {
            addToQueue(event.getUser().toLowerCase());
        }
    });

    /**
     * @event ircChannelMessage
     * @usestransformers global local twitch noevent
     */
    $.bind('ircChannelMessage', function (event) {
        if ($.isOnline($.channelName) && autoGreetEnabled && !onJoin) {
            addToQueue(event.getSender().toLowerCase());
        }
    });

    function transformers() {
        /*
        * @localtransformer sender
        * @formula (sender) The display name of the user being greeted
        * @cached
        */
        function sender(args) {
            return {
                result: $.usernameResolveIgnoreEx(args.customArgs['sender']),
                cache: true
            }
        }
        /*
        * @localtransformer rawsender
        * @formula (rawsender) The login name of the user being greeted
        * @cached
        */
        function rawsender(args) {
            return {
                result: args.customArgs['sender'],
                cache: true
            }
        }
        /*
        * @localtransformer rank
        * @formula (rank) The rank and username of the user being greeted
        * @cached
        */
        function rank(args) {
            return {
                result: $.resolveRank(args.customArgs['sender']),
                cache: true
            }
        }

        return {
            sender: sender,
            rawsender: rawsender,
            rank: rank,
            // Viewers can be allowed to set their own greeting, so (api) and its saved secrets do not run here
            api: function () {
                return {result: ''};
            }
        }
    }

    let localTransformers = transformers();
    // Allowlist of global transformer labels permitted in greetings (viewers may set their own via userSelfService)
    const ALLOWED_GREETING_LABELS = ['basic', 'time', 'math', 'points', 'channel', 'stream'];

    function addToQueue(sender) {
        let message = $.optIniDbString('greeting', sender),
            lastUserGreeting = $.getIniDbNumber('greetingCoolDown', sender, 0),
            now = $.systemTime(),
            allowedLabels = ALLOWED_GREETING_LABELS;

        if (allowAlertTags) {
            allowedLabels = allowedLabels.concat(['alerts']);
        }

        if (allowFileTags) {
            allowedLabels = allowedLabels.concat(['file']);
        }

        if (lastUserGreeting + greetingCooldown < now) {
            if (message.isPresent()) {
                message = $.transformers.tags(null, message.get(), ['twitch', ['noevent']], {
                    localTransformers: localTransformers,
                    globalTransformerAnyLabels: allowedLabels,
                    customArgs: {'sender': sender}
                });

                greetingQueue.add(message);

                $.inidb.set('greetingCoolDown', sender, now);
            }
        }
    }

    /**
     * @function doUserGreetings
     * Provides timer function for sending greetings into chat. Will delete messages if the
     * host disables autoGreetings in the middle of a loop.  The reason for a delay is to
     * ensure that the output queue does not become overwhelmed.
     */
    function doUserGreetings() {
        setInterval(function () {

            /* Send a greeting out into chat. */
            if (!greetingQueue.isEmpty() && autoGreetEnabled) {
                $.say(greetingQueue.poll());
            }

            /* There are greetings, however, autoGreet has been disabled, so destroy the queue. */
            if (!greetingQueue.isEmpty() && !autoGreetEnabled) {
                greetingQueue = new Packages.java.util.concurrent.ConcurrentLinkedQueue;
            }

        }, 15000, 'scripts::systems::greetingSystem.js');
    }

    /**
     * @function greetingspanelupdate
     */
    function greetingspanelupdate() {
        autoGreetEnabled = $.getIniDbBoolean('greetingSettings', 'autoGreetEnabled');
        defaultJoinMessage = $.getIniDbString('greetingSettings', 'defaultJoin');
        greetingCooldown = $.getIniDbNumber('greetingSettings', 'cooldown');
    }

    /**
     * @event command
     */
    $.bind('command', function (event) {
        let sender = event.getSender().toLowerCase(),
                command = event.getCommand(),
                args = event.getArgs(),
                action = args[0],
                cooldown,
                message,
                username,
                isSilent;

        /**
         * @commandpath greeting - Base command for controlling greetings.
         */
        if ($.equalsIgnoreCase(command, 'greeting')) {
            if (!action) {
                if ($.checkUserPermission(sender, event.getTags(), $.PERMISSION.Admin)) {
                    $.say($.whisperPrefix(sender) + $.lang.get('greetingsystem.generalusage.admin'));
                } else if (userSelfService) {
                    $.say($.whisperPrefix(sender) + $.lang.get('greetingsystem.generalusage.other'));
                }
                return;
            }

            /**
             * @commandpath greeting cooldown [hours] - Cooldown in hours before displaying a greeting for a person rejoining chat.
             */
            if ($.equalsIgnoreCase(action, 'cooldown')) {
                if (!args[1]) {
                    $.say($.whisperPrefix(sender) + $.lang.get('greetingsystem.cooldown.usage'));
                    return;
                }

                cooldown = parseInt(args[1]);
                if (isNaN(cooldown)) {
                    $.say($.whisperPrefix(sender) + $.lang.get('greetingsystem.cooldown.usage'));
                    return;
                }

                greetingCooldown = cooldown * 36e5; // Convert hours to ms
                $.inidb.set('greetingSettings', 'cooldown', greetingCooldown);
                $.say($.whisperPrefix(sender) + $.lang.get('greetingsystem.cooldown.success', cooldown));
                return;
            }

            /**
             * @commandpath greeting toggle - Enable/disable the greeting system.
             */
            if ($.equalsIgnoreCase(action, 'toggle')) {
                autoGreetEnabled = !autoGreetEnabled;
                $.setIniDbBoolean('greetingSettings', 'autoGreetEnabled', autoGreetEnabled);
                if (autoGreetEnabled) {
                    $.say($.whisperPrefix(sender) + $.lang.get('greetingsystem.set.autogreet.enabled', $.viewer.getByLogin($.botName).name()));
                } else {
                    $.say($.whisperPrefix(sender) + $.lang.get('greetingsystem.set.autogreet.disabled', $.viewer.getByLogin($.botName).name()));
                }
                return;
            }

            /**
             * @commandpath greeting setdefault - Set the default greeting message
             */
            if ($.equalsIgnoreCase(action, 'setdefault')) {
                message = args.splice(1, args.length - 1).join(' ');

                if (!message) {
                    $.say($.whisperPrefix(sender) + $.lang.get('greetingsystem.generalusage.admin'));
                    return;
                }

                $.inidb.set('greetingSettings', 'defaultJoin', message);
                defaultJoinMessage = message;
                $.say($.whisperPrefix(sender) + $.lang.get('greetingsystem.set.default.success', defaultJoinMessage));
                return;
            }

            /**
             * @commandpath greeting enable [default | message] - Enable greetings and use the default or set a message.
             */
            if ($.equalsIgnoreCase(action, 'enable') && userSelfService) {
                message = args.splice(1, args.length - 1).join(' ');

                if (!message) {
                    $.say($.whisperPrefix(sender) + $.lang.get('greetingsystem.generalusage.other'));
                    return;
                }

                if ($.equalsIgnoreCase(message, 'default')) {
                    $.inidb.set('greeting', sender, defaultJoinMessage);
                } else {
                    $.inidb.set('greeting', sender, message);
                }

                $.say($.whisperPrefix(sender) + $.lang.get('greetingsystem.set.personal.success', $.getIniDbString('greeting', sender)));
                return;
            }

            /**
             * @commandpath greeting set [username] [default | message] - Set greetings for a user and use the default or set a message.
             */
            if ($.equalsIgnoreCase(action, 'set') || $.equalsIgnoreCase(action, 'setsilent')) {
                isSilent = $.equalsIgnoreCase(action, 'setsilent');
                username = args[1].toLowerCase();
                message = args.splice(2, args.length - 1).join(' ');

                if (!message || !username) {
                    if (!isSilent) {
                        $.say($.whisperPrefix(sender) + $.lang.get('greetingsystem.generalusage.other'));
                    }
                    return;
                }

                if ($.equalsIgnoreCase(message, 'default')) {
                    $.inidb.set('greeting', username, defaultJoinMessage);
                } else {
                    $.inidb.set('greeting', username, message);
                }
                if (!isSilent) {
                    $.say($.whisperPrefix(sender) + $.lang.get('greetingsystem.set.success', username, $.getIniDbString('greeting', username)));
                }
                return;
            }

            /**
             * @commandpath greeting remove [username] - Delete a users greeting and automated greeting at join
             */
            if ($.equalsIgnoreCase(action, 'remove') || $.equalsIgnoreCase(action, 'removesilent')) {
                isSilent = $.equalsIgnoreCase(action, 'removesilent');
                username = args[1].toLowerCase();

                if (args[1] === undefined) {
                    if (!isSilent) {
                        $.say($.whisperPrefix(sender) + $.lang.get('greetingsystem.remove.error'));
                    }
                    return;
                }
                if ($.inidb.exists('greeting', args[1])) {
                    $.inidb.del('greeting', args[1]);
                    if (!isSilent) {
                        $.say($.whisperPrefix(sender) + $.lang.get('greetingsystem.remove.success', args[1]));
                    }
                }
                return;
            }

            /**
             * @commandpath greeting disable - Delete personal greeting and automated greeting at join
             */
            if ($.equalsIgnoreCase(action, 'disable') && userSelfService) {
                if ($.inidb.exists('greeting', sender)) {
                    $.inidb.del('greeting', sender);
                    $.say($.whisperPrefix(sender) + $.lang.get('greetingsystem.remove.personal.success'));
                }
                return;
            }

            /**
             * @commandpath greeting toggleblockselfservice - Toggles between users being allowed or prevented to set their own greeting message
             */
            if ($.equalsIgnoreCase(action, 'toggleuserselfservice')) {
                userSelfService = !userSelfService;
                $.inidb.SetBoolean('greetingSettings', '', 'userSelfService', userSelfService);
                if (userSelfService) {
                    $.say($.whisperPrefix(sender) + $.lang.get('greetingsystem.set.userselfservice.on'));
                } else {
                    $.say($.whisperPrefix(sender) + $.lang.get('greetingsystem.set.userselfservice.off'));
                }
                return;
            }

            /**
             * @commandpath greeting toggleonjoin - Toggles if greetings are sent when a users joins the chat or when a user first sends a message
             */
            if ($.equalsIgnoreCase(action, 'toggleonjoin')) {
                onJoin = !onJoin;
                $.inidb.SetBoolean('greetingSettings', '', 'onJoin', onJoin);
                if (onJoin) {
                    $.say($.whisperPrefix(sender) + $.lang.get('greetingsystem.set.onJoin.on'));
                } else {
                    $.say($.whisperPrefix(sender) + $.lang.get('greetingsystem.set.onJoin.off'));
                }
                return;
            }

            /**
             * @commandpath greeting togglealerttags - Toggles if alert tags are allowed in greeting messages
             */
            if ($.equalsIgnoreCase(action, 'togglealerttags')) {
                allowAlertTags = !allowAlertTags;
                $.inidb.SetBoolean('greetingSettings', '', 'allowAlertTags', allowAlertTags);
                if (allowAlertTags) {
                    $.say($.whisperPrefix(sender) + $.lang.get('greetingsystem.set.allowAlertTags.on'));
                } else {
                    $.say($.whisperPrefix(sender) + $.lang.get('greetingsystem.set.allowAlertTags.off'));
                }
                return;
            }

            /**
             * @commandpath greeting togglefiletags - Toggles if file tags are allowed in greeting messages
             */
            if ($.equalsIgnoreCase(action, 'togglefiletags')) {
                allowFileTags = !allowFileTags;
                $.inidb.SetBoolean('greetingSettings', '', 'allowFileTags', allowFileTags);
                if (allowFileTags) {
                    $.say($.whisperPrefix(sender) + $.lang.get('greetingsystem.set.allowFileTags.on'));
                } else {
                    $.say($.whisperPrefix(sender) + $.lang.get('greetingsystem.set.allowFileTags.off'));
                }
                return;
            }
        }
    });

    /**
     * @event initReady
     */
    $.bind('initReady', function () {
        $.registerChatCommand('./systems/greetingSystem.js', 'greeting', $.PERMISSION.Regular);
        $.registerChatSubcommand('greeting', 'cooldown', $.PERMISSION.Admin);
        $.registerChatSubcommand('greeting', 'toggle', $.PERMISSION.Admin);
        $.registerChatSubcommand('greeting', 'set', $.PERMISSION.Mod);
        $.registerChatSubcommand('greeting', 'setsilent', $.PERMISSION.Admin);
        $.registerChatSubcommand('greeting', 'setdefault', $.PERMISSION.Mod);
        $.registerChatSubcommand('greeting', 'enable', $.PERMISSION.Regular);
        $.registerChatSubcommand('greeting', 'remove', $.PERMISSION.Mod);
        $.registerChatSubcommand('greeting', 'removesilent', $.PERMISSION.Admin);
        $.registerChatSubcommand('greeting', 'disable', $.PERMISSION.Regular);
        $.registerChatSubcommand('greeting', 'toggleuserselfservice', $.PERMISSION.Admin);
        $.registerChatSubcommand('greeting', 'toggleonjoin', $.PERMISSION.Admin);
        $.registerChatSubcommand('greeting', 'togglealerttags', $.PERMISSION.Admin);
        $.registerChatSubcommand('greeting', 'togglefiletags', $.PERMISSION.Admin);

        doUserGreetings();
    });

    $.greetingspanelupdate = greetingspanelupdate;
})();
