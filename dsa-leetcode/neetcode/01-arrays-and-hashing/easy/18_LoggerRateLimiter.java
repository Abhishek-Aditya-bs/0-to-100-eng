/*
Problem 18: Logger Rate Limiter  [Arrays & Hashing | Easy]
LeetCode: 359 - https://leetcode.com/problems/logger-rate-limiter/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Design a logger system that receives a stream of messages along with timestamps. Each
unique message should be printed AT MOST ONCE every 10 seconds (i.e. a message printed
at time t may only be printed again at time t + 10 or later).
Implement Logger:
  - Logger()                            initializes the logger.
  - boolean shouldPrintMessage(int timestamp, String message)
        returns true if the message should be printed at the given timestamp, otherwise
        false. It is guaranteed that calls arrive in chronological (non-decreasing) order.

Constraints:
- 0 <= timestamp <= 1e9; timestamps are non-decreasing across calls.
- 1 <= message.length <= 30; up to 1e4 calls.

Example:
  Logger log = new Logger();
  log.shouldPrintMessage(1, "foo");   // true  (first time)
  log.shouldPrintMessage(2, "bar");   // true  (first time)
  log.shouldPrintMessage(3, "foo");   // false (only 2s since "foo")
  log.shouldPrintMessage(8, "bar");   // false (only 6s since "bar")
  log.shouldPrintMessage(11, "foo");  // true  (10s passed since t=1)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Keep a log of every (message, timestamp) ever printed in a list. On each call, scan the
list for the most recent print of this message and compare the gap to 10 seconds. With
m stored entries each call is O(m), so the whole stream is O(m^2), and the list grows
unboundedly. Correct but slow and memory-heavy.

--- OPTIMAL (how I'd explain it in an interview) ---
Store in a HashMap the EARLIEST next timestamp at which each message is allowed to print
(lastSeen + 10). On a call, if the message is unseen or the current timestamp is >= its
stored allowed time, print it (return true) and update the map to timestamp + 10;
otherwise return false. Each call is O(1) average. Optional refinement: since calls are
chronological you could prune old entries, but the map approach is the standard answer.
*/

import java.util.HashMap;
import java.util.Map;

class LoggerRateLimiter {
    // message -> earliest timestamp at which it may be printed again.
    private final Map<String, Integer> nextAllowed;

    public LoggerRateLimiter() {
        nextAllowed = new HashMap<>();
    }

    public boolean shouldPrintMessage(int timestamp, String message) {
        // Print if we've never seen it, or enough time has elapsed.
        if (!nextAllowed.containsKey(message) || timestamp >= nextAllowed.get(message)) {
            nextAllowed.put(message, timestamp + 10); // block reprints for the next 10s
            return true;
        }
        return false; // still within the 10-second cooldown
    }

    public static void main(String[] args) {
        LoggerRateLimiter log = new LoggerRateLimiter();
        System.out.println(log.shouldPrintMessage(1, "foo"));  // true
        System.out.println(log.shouldPrintMessage(2, "bar"));  // true
        System.out.println(log.shouldPrintMessage(3, "foo"));  // false
        System.out.println(log.shouldPrintMessage(8, "bar"));  // false
        System.out.println(log.shouldPrintMessage(10, "foo")); // false (gap is 9s)
        System.out.println(log.shouldPrintMessage(11, "foo")); // true  (gap is 10s)
    }
}

/* COMPLEXITY: Time O(1) per call, Space O(u) for u distinct messages.  TIPS/GOTCHAS:
   The window is inclusive at +10 (gap must be >= 10); store next-allowed time, not last-seen. */
