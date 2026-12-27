/*
Problem 07: Time Taken to Cross the Door  [Arrays & Hashing | Hard]
LeetCode: 2534 - https://leetcode.com/problems/time-taken-to-cross-the-door/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
There are n persons (0..n-1) and a single door; each person crosses exactly once,
taking one second. arrival is a NON-DECREASING array where arrival[i] is when person
i reaches the door. state[i] = 0 means person i wants to ENTER, 1 means EXIT.
When more than one person could cross at a given second, the tie-break rules are:
  - If the door was NOT used the previous second -> EXIT goes first.
  - If it was last used to ENTER -> ENTER goes first.
  - If it was last used to EXIT -> EXIT goes first.
  - Among people in the chosen direction, smallest index goes first.
A person may wait (without crossing) to respect these rules.
Return answer[] where answer[i] is the second person i crosses.
Constraints: n == arrival.length == state.length; 1 <= n <= 10^5;
             0 <= arrival[i] <= n; arrival non-decreasing; state[i] in {0,1}.

Example:
  Input:  arrival = [0,1,1,2,4], state = [0,1,0,0,1]
  Output: [0,3,1,2,4]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Simulate second by second: at each tick scan all not-yet-crossed people who have
arrived, pick the eligible one by the rules, and advance time. Re-scanning the full
set of waiting people at every second is O(n) per tick and the timeline can stretch
well past n seconds, giving roughly O(n^2) — too slow for n = 10^5.

--- OPTIMAL (how I'd explain it in an interview) ---
Two FIFO queues (one for enterers, one for exiters) keyed by index order. Walk a
clock t; whenever someone's arrival <= t, push them into their queue. Each second,
let exiters go by default when the door was idle or last used to exit, and let
enterers go when the door was last used to enter (state 0). Pop one person from the
preferred queue, record t as their crossing time, and update the "last direction".
If nobody has arrived yet, jump t forward to the next arrival. Each person is
enqueued and dequeued once, so this is O(n).
*/

import java.util.ArrayDeque;
import java.util.Deque;

class TimeTakenToCrossTheDoor {

    public int[] timeTaken(int[] arrival, int[] state) {
        int n = arrival.length;
        int[] answer = new int[n];

        Deque<Integer> enter = new ArrayDeque<>(); // indices wanting to enter (state 0)
        Deque<Integer> exit = new ArrayDeque<>();  // indices wanting to exit  (state 1)

        int i = 0;          // next person (by arrival order) to admit into the queues
        long t = 0;         // current second
        // lastDir: 1 means "previous second was idle OR an exit" (so exit is preferred),
        //          0 means the previous second was an enter (so enter is preferred).
        int lastDir = 1;

        while (i < n || !enter.isEmpty() || !exit.isEmpty()) {
            // If both queues are empty, fast-forward time to the next arrival.
            if (enter.isEmpty() && exit.isEmpty() && arrival[i] > t) {
                t = arrival[i];
            }
            // Enqueue everyone who has arrived by time t.
            while (i < n && arrival[i] <= t) {
                if (state[i] == 0) enter.offer(i);
                else exit.offer(i);
                i++;
            }

            // Decide who crosses this second based on lastDir and availability.
            if (!enter.isEmpty() && !exit.isEmpty()) {
                // Both want the door: follow the previous-second preference.
                if (lastDir == 0) {            // last was enter -> enter continues
                    answer[enter.poll()] = (int) t;
                    lastDir = 0;
                } else {                       // idle or last exit -> exit goes
                    answer[exit.poll()] = (int) t;
                    lastDir = 1;
                }
            } else if (!enter.isEmpty()) {
                answer[enter.poll()] = (int) t;
                lastDir = 0;
            } else if (!exit.isEmpty()) {
                answer[exit.poll()] = (int) t;
                lastDir = 1;
            } else {
                // No one available yet (queues empty, more arrivals later); skip ahead.
                lastDir = 1; // door idle this second
            }
            t++; // each crossing (or idle second) advances the clock by one
        }
        return answer;
    }

    public static void main(String[] args) {
        TimeTakenToCrossTheDoor s = new TimeTakenToCrossTheDoor();
        int[] r1 = {0, 1, 1, 2, 4}, st1 = {0, 1, 0, 0, 1};
        System.out.print("Test 1: ");
        printArr(s.timeTaken(r1, st1)); // [0, 3, 1, 2, 4]

        int[] r2 = {0, 0, 0}, st2 = {1, 0, 1};
        System.out.print("Test 2: ");
        printArr(s.timeTaken(r2, st2)); // [0, 2, 1]
    }

    private static void printArr(int[] a) {
        StringBuilder sb = new StringBuilder("[");
        for (int k = 0; k < a.length; k++) {
            if (k > 0) sb.append(", ");
            sb.append(a[k]);
        }
        System.out.println(sb.append("]"));
    }
}

/* COMPLEXITY: Time O(n) (each person enqueued/dequeued once), Space O(n) for the two queues.
   TIPS/GOTCHAS: Track the previous second's direction; a door that was idle defaults to
   "exit preferred". Fast-forward t to the next arrival when both queues are empty to keep
   it linear instead of ticking through dead seconds. */
