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
package tv.phantombot.event.command;

/**
 * The outcome of dispatching a {@link CommandEvent}
 *
 * @param status The {@link Status} of the command
 * @param command The command the status applies to. If an alias was sent, this is the command that the alias resolved to
 * @param retryAfter The number of seconds until the command can be used again if the status is {@link Status#COOLDOWN}; otherwise {@code 0}
 */
public record CommandResult(Status status, String command, int retryAfter) {

    /**
     * Possible outcomes
     */
    public enum Status {
        /**
         * All checks passed and the command was passed to its module. This does not indicate if the module considers the command successful
         */
        RAN,
        /**
         * The command is an alias of multiple commands, which have all been dispatched. Their individual outcomes are not tracked
         */
        ALIAS_DISPATCHED,
        /**
         * The outcome is not known yet, either because the command was queued until the bot is ready or it is still waiting to be processed. It may
         * still run
         */
        PENDING,
        /**
         * The bot is still starting and the command is not registered yet. It was not run, and can be sent again once the bot is ready
         */
        NOT_READY,
        /**
         * The command does not exist, or is an alias that does not contain any commands
         */
        NOT_FOUND,
        /**
         * The command is disabled
         */
        DISABLED,
        /**
         * The module that owns the command is disabled
         */
        MODULE_DISABLED,
        /**
         * The command is restricted to when the stream is online or offline, or the sub-command does not exist
         */
        RESTRICTED,
        /**
         * Commands are paused
         */
        PAUSED,
        /**
         * The sender does not have permission to use the command
         */
        NO_PERMISSION,
        /**
         * The sender does not have enough points to use the command
         */
        INSUFFICIENT_POINTS,
        /**
         * The command is on cooldown
         */
        COOLDOWN,
        /**
         * An exception was thrown while checking the command
         */
        ERROR
    }
}
