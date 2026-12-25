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

import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;

import com.gmt2001.twitch.tmi.TMIMessage;
import com.gmt2001.twitch.tmi.processors.PrivMsgTMIProcessor;

import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;
import tv.phantombot.CaselessProperties;
import tv.phantombot.event.Event;

public class CommandEvent extends Event {

    private final String sender;
    private final String command;
    private final String alias;
    private final String arguments;
    private final Map<String, String> tags;
    private final String[] args;
    private boolean handeled = false;
    private Sinks.One<CommandResult> result = Sinks.one();

    /**
     * Class constructor for this event without tags. Always send tags if you can.
     *
     * @param sender
     * @param command
     * @param arguments
     */
    public CommandEvent(String sender, String command, String arguments) {
        this(sender, command, arguments, new HashMap<>());
    }

    /**
     * Class constructor for this event without tags. Always send tags if you can.
     *
     * @param sender
     * @param command
     * @param alias
     * @param arguments
     */
    public CommandEvent(String sender, String command, String alias, String arguments) {
        this(sender, command, alias, arguments, new HashMap<>());
    }

    /**
     * Class constructor for this event.
     *
     * @param sender
     * @param command
     * @param alias
     * @param arguments
     * @param tags
     */
    public CommandEvent(String sender, String command, String arguments, Map<String, String> tags) {
         this(sender, command, command, arguments, tags);
    }

    /**
     * Class constructor for this event.
     *
     * @param sender
     * @param command
     * @param alias
     * @param arguments
     * @param tags
     */
    public CommandEvent(String sender, String command, String alias, String arguments, Map<String, String> tags) {
        super();
        if (sender == null) {
            throw new NullPointerException("sender");
        }
        if (command == null) {
            throw new NullPointerException("command");
        }
        if (alias == null || alias.isBlank()) {
            alias = command;
        }
        if (command.isBlank()) {
            throw new IllegalArgumentException("command");
        }
        if (command.charAt(0) == CaselessProperties.instance().getPropertyAsChar("commandprefix", '!')) {
            command = command.substring(1);
        }
        this.sender = sender;
        this.command = command;
        this.alias = alias;
        this.arguments = arguments;
        this.args = this.parse();
        this.tags = (tags == null ? new HashMap<>() : tags);
    }

    private String[] parse() {
        return parseArgs(this.arguments, ' ', -1, false).toArray(String[]::new);
    }

    /**
     * Method that parses the command arguments. Double quotes can be used to prevent an argument containing the delimiter from splitting. Double
     * quotes that are literals can be escaped with backslash. Backslash requires escaping with another backslash.
     *
     * @param arguments The arguments as a single string
     * @param delimiter The delimiter by which arguments are split. Can be any char except double-quote or backslash
     * @param limit The maximum number of arguments to return. -1 indicates unlimited. Once limit is reached, the delimiter is automatically escaped
     * @param limitNoEscape If set true and limit &gt; 0, the argument at position limit is treated as a literal string, as if all quotes,
     * backslashes, and delimiters are already escaped
     *
     * @return A List&lt;String&gt; of arguments
     */
    public static List<String> parseArgs(String arguments, char delimiter, int limit, boolean limitNoEscape) {
        if (delimiter == '"' || delimiter == '\\') {
            throw new IllegalArgumentException("Can not use double-quote(\") or backslash(\\) as a delimiter");
        }

        List<String> tmpArgs = new LinkedList<>();
        boolean inquote = false;
        boolean escape = false;
        StringBuilder tmpStr = new StringBuilder();
        if (limit > 0) {
            limit--;
        }

        for (char c : arguments.toCharArray()) {
            if (c == '\\' && !escape && (limit == -1 || tmpArgs.size() < limit || !limitNoEscape)) {
                escape = true;
            } else if (c == '"' && !escape && (limit == -1 || tmpArgs.size() < limit || !limitNoEscape)) {
                inquote = !inquote;
            } else if (!inquote && c == delimiter && (limit == -1 || tmpArgs.size() < limit)) {
                if (tmpStr.length() > 0) {
                    tmpArgs.add(tmpStr.toString());
                    tmpStr.setLength(0);
                }
            } else {
                tmpStr.append(c);
                escape = false;
            }
        }

        if (tmpStr.length() > 0) {
            tmpArgs.add(tmpStr.toString());
        }

        return tmpArgs;
    }

    /**
     * Indicates if the given message appears to be a command, defined as exclamation point {@code !} followed by any character except for a space
     *
     * @param message The message to check
     * @return {@code true} if the message appears to be a command; false if nick or parameters is {@code null}, or the message does not appear to be a command
     */
    public static boolean isCommand(TMIMessage message) {
        if (message.nick() == null || message.parameters() == null) {
            return false;
        }

        return isCommand(PrivMsgTMIProcessor.stripAction(message.parameters()));
    }

    /**
     * Indicates if the given message appears to be a command, defined as exclamation point {@code !} followed by any character except for a space
     *
     * @param message The message to check
     * @return {@code true} if the message appears to be a command
     */
    public static boolean isCommand(String message) {
        /**
         * @botproperty commandprefix - A single character, used as the command prefix for Twitch. Default `'!'`
         * @botpropertycatsort commandprefix 100 20 Twitch
         */
        return message.charAt(0) == CaselessProperties.instance().getPropertyAsChar("commandprefix", '!') && message.indexOf(' ') != 1;
    }

    /**
     * Converts the given message into a CommandEvent
     *
     * @param sender The sender of the message
     * @param message The message to convert
     * @param tags Any IRCv3 tags attached to the message
     * @return {@code null} if {@link #isCommand(java.lang.String)} returns {@code false}; otherwise a {@link CommandEvent}
     */
    public static CommandEvent asCommand(String sender, String message, Map<String, String> tags) {
        if (isCommand(message)) {
            int idx = message.indexOf(' ');
            return new CommandEvent(sender, idx > 1 ? message.substring(1, idx) : message.substring(1),
                    idx == -1 ? "" : message.substring(idx + 1), tags);
        }

        return null;
    }

    /**
     * Marks this command as handeled
     */
    public synchronized void handeled() {
        this.handeled = true;
    }

    /**
     * Indicates if this command has been handeled
     *
     * @return {@code true} if handeled
     */
    public boolean isHandeled() {
        return this.handeled;
    }

    /**
     * Reports the outcome of this command. Only the first reported outcome is kept
     *
     * @param status The outcome
     */
    public void result(CommandResult.Status status) {
        this.result(status, 0);
    }

    /**
     * Reports the outcome of this command. Only the first reported outcome is kept
     *
     * @param status The outcome
     * @param retryAfter The number of seconds until the command can be used again
     */
    public void result(CommandResult.Status status, int retryAfter) {
        this.result.tryEmitValue(new CommandResult(status, this.getCommand(), retryAfter));
    }

    /**
     * Returns a {@link Mono} which emits the outcome of this command, once it has been reported. There is no guarantee that an outcome is ever
     * reported, so subscribers should set a timeout
     *
     * @return The {@link Mono}
     */
    public Mono<CommandResult> resultMono() {
        return this.result.asMono();
    }

    /**
     * Causes the outcome of this command to be reported to the subscribers of another command, such as the alias that triggered this command. Must
     * be called before this event is posted
     *
     * @param source The command to report to
     */
    public void reportResultTo(CommandEvent source) {
        this.result = source.result;
    }

    /**
     * Method that will return the sender of this command.
     *
     * @return sender
     */
    public String getSender() {
        return this.sender;
    }

    /**
     * Method that will return the command name.
     *
     * @return
     */
    public String getCommand() {
        return this.command.toLowerCase();
    }

    /**
     * Method that will return if this command was triggered by an alias.
     * @return
     */
    public boolean isAlias() {
        return !this.alias.equalsIgnoreCase(this.command);
    }

    /**
     * Method that will return the alias name.
     *
     * @return
     */
    public String getAlias() {
        return this.alias.toLowerCase();
    }

    /**
     * Method that will return the string of arguments.
     *
     * @return arguments
     */
    public String getArguments() {
        return this.arguments;
    }

    /**
     * Method that will return the array of arguments.
     *
     * @return args
     */
    public String[] getArgs() {
        return this.args.clone();
    }

    /**
     * Method that returns the IRCv3 tags in a map.
     *
     * @return tags
     */
    public Map<String, String> getTags() {
        return this.tags;
    }

    /**
     * Method that returns this object as a string.
     *
     * @return
     */
    @Override
    public String toString() {
        return "CommandEvent -> { command: [" + this.command + "] alias: [" + this.alias + "] sender: [" + this.sender + "] arguments: [" + this.arguments + "] tags: [" + this.tags + "] }";
    }
}
