package com.socialmedia.admin.usernotify;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Set;

/**
 * The words users see. Written so that nothing internal can leak: no internal notes, no admin names, no report details, never who
 * reported. The only admin-authored text included is text the admin wrote *for the user* (the "message for the user" field, an appeal
 * decision, or a request for more information).
 */
public final class UserNotice {
    public record Notice(String title, String body, boolean email) {}

    /** Events a person cannot see in the app if they are signed out or banned, so these are also emailed. */
    static final Set<String> EMAILED = Set.of("SUSPENDED", "BANNED", "ACCOUNT_RESTRICTED", "RESTRICTION_LIFTED", "SUSPENSION_ENDED", "APPEAL_INFO_REQUESTED", "APPEAL_APPROVED", "APPEAL_REDUCED", "APPEAL_REJECTED");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM yyyy 'at' HH:mm 'UTC'", Locale.ENGLISH).withZone(ZoneOffset.UTC);
    private static final String HOW = " If you think this is a mistake, you can appeal.";
    private UserNotice() {}

    /** @param message text the admin wrote for the user (may be null); @param extra event specific: end date text, content kind, group name, ... */
    public static Notice build(String event, String message, String extra, Instant until, long refId) {
        String m = message == null || message.isBlank() ? "" : " " + clean(message);
        String end = until == null ? "" : " until " + DAY.format(until);
        String ref = " Reference: #" + refId + ".";
        String kind = extra == null ? "content" : extra.toLowerCase(Locale.ENGLISH);   // "post", "story"... (lower case reads naturally)
        String name = extra == null || extra.isBlank() ? "your group" : clean(extra);   // a group name keeps the owner's own capitalisation
        return switch (event) {
            case "WARNING" -> n(event, "You received a warning", "Something you did went against our community guidelines." + m + " Further violations may lead to restrictions." + HOW + ref);
            case "SUSPENDED" -> n(event, "Your account is suspended", "Your account is suspended" + end + " for violating our community guidelines." + m + HOW + ref);
            case "BANNED" -> n(event, "Your account has been banned", "Your account has been permanently banned for violating our community guidelines." + m + HOW + ref);
            case "RESTRICTED" -> n(event, "Some features are restricted", "You are limited in: " + extra + end + "." + m + HOW + ref);
            case "ACCOUNT_RESTRICTED" -> n(event, "Your account is restricted", "Your account has limited features" + end + "." + m + HOW + ref);
            case "RESTRICTION_LIFTED" -> n(event, "Your restriction was lifted", "A restriction on your account has been lifted." + m + ref);
            case "SUSPENSION_ENDED" -> n(event, "Your suspension has ended", "Your suspension is over and you can use your account again. Please keep to our community guidelines." + ref);
            case "RESTRICTION_ENDED" -> n(event, "A restriction has ended", "A temporary restriction on your account has ended." + ref);
            case "CONTENT_HIDDEN" -> n(event, "Your " + kind + " was hidden", "Your " + kind + " is hidden while we review it, because it may go against our community guidelines." + HOW + ref);
            case "CONTENT_REMOVED" -> n(event, "Your " + kind + " was removed", "Your " + kind + " was removed for going against our community guidelines." + HOW + ref);
            case "CONTENT_RESTRICTED" -> n(event, "Your " + kind + " has limited visibility", "Your " + kind + " now has limited visibility." + HOW + ref);
            case "CONTENT_RESTORED" -> n(event, "Your " + kind + " was restored", "Your " + kind + " is visible again. Sorry for the trouble." + ref);
            case "GROUP_RESTRICTED" -> n(event, "Your group is restricted", "Only admins can send messages in your group \"" + name + "\" for now." + HOW + ref);
            case "GROUP_SUSPENDED" -> n(event, "Your group is suspended", "Your group \"" + name + "\" is read-only and cannot add members for now." + HOW + ref);
            case "GROUP_RESTORED" -> n(event, "Your group is back to normal", "Your group \"" + name + "\" has no restrictions any more." + ref);
            case "APPEAL_INFO_REQUESTED" -> n(event, "We need more information about your appeal", "To review your appeal we need more from you: " + clean(extra == null ? "" : extra) + ref);
            case "APPEAL_APPROVED" -> n(event, "Your appeal was approved", "We reversed the decision." + (extra == null || extra.isBlank() ? "" : " " + clean(extra)) + ref);
            case "APPEAL_REDUCED" -> n(event, "Your appeal was partly approved", "We shortened your restriction" + end + "." + (extra == null || extra.isBlank() ? "" : " " + clean(extra)) + ref);
            case "APPEAL_REJECTED" -> n(event, "Your appeal was not approved", "After review, the decision stands." + (extra == null || extra.isBlank() ? "" : " " + clean(extra)) + ref);
            default -> throw new IllegalArgumentException("Unknown notice event: " + event);
        };
    }

    private static Notice n(String event, String title, String body) { return new Notice(title, cut(body, 950), EMAILED.contains(event)); }
    /** One line, no markup, bounded: this text goes into push notifications and emails. */
    static String clean(String s) { return cut(s.replaceAll("[\\r\\n\\t]+", " ").replaceAll("[<>]", "").trim(), 400); }
    private static String cut(String s, int n) { return s.length() <= n ? s : s.substring(0, n - 1) + "…"; }
}
