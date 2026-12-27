/*
Problem 14: Open The Lock  [Graphs | Medium]
LeetCode: 752 - https://leetcode.com/problems/open-the-lock/

--- PROBLEM STATEMENT ---
A lock has 4 circular wheels, each with digits 0-9 that wrap around (0<->9). It starts at
"0000". One move turns one wheel up or down by one slot. `deadends` lists states the lock
must never display (if reached, it jams). Given a `target`, return the minimum number of
moves to open the lock, or -1 if impossible.
Constraints: 1 <= deadends.length <= 500; target.length == 4; states are 4 digits.

Example:
Input:  deadends = ["0201","0101","0102","1212","2002"], target = "0202"
Output: 6
("0000" -> "1000" -> "1100" -> "1200" -> "1201" -> "1202" -> "0202")

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
I could DFS through every reachable combination tracking depth, but the state graph has up
to 10^4 nodes with many cycles, so naive recursion revisits states endlessly and won't
give the minimum without heavy memoization. Trying all permutations of moves blindly is
exponential and impractical.

--- OPTIMAL (how I'd explain it in an interview) ---
Model each 4-digit combination as a node; each node has 8 neighbors (turn one of 4 wheels
up or down, with wraparound). All move costs are 1, so BFS from "0000" yields the minimum
number of moves to reach `target`. I keep a visited set seeded with the deadends so I never
expand or enter a jammed state, and I short-circuit if "0000" itself is a deadend. There
are at most 10^4 states, so BFS is fast.
*/

import java.util.*;

class OpenTheLock {

    public int openLock(String[] deadends, String target) {
        Set<String> dead = new HashSet<>(Arrays.asList(deadends));
        if (dead.contains("0000")) return -1; // can't even start
        if (target.equals("0000")) return 0;

        Set<String> visited = new HashSet<>(dead); // treat deadends as already blocked
        Deque<String> queue = new ArrayDeque<>();
        queue.add("0000");
        visited.add("0000");
        int moves = 0;

        // Standard level-order BFS; each level = one extra move.
        while (!queue.isEmpty()) {
            int size = queue.size();
            moves++;
            for (int i = 0; i < size; i++) {
                String state = queue.poll();
                for (String next : neighbors(state)) {
                    if (visited.contains(next)) continue;
                    if (next.equals(target)) return moves;
                    visited.add(next);
                    queue.add(next);
                }
            }
        }
        return -1; // target unreachable
    }

    // Generate the 8 states reachable by turning one wheel up or down.
    private List<String> neighbors(String state) {
        List<String> res = new ArrayList<>(8);
        char[] arr = state.toCharArray();
        for (int i = 0; i < 4; i++) {
            char original = arr[i];
            int d = original - '0';
            // turn up (wrap 9->0)
            arr[i] = (char) ('0' + (d + 1) % 10);
            res.add(new String(arr));
            // turn down (wrap 0->9)
            arr[i] = (char) ('0' + (d + 9) % 10);
            res.add(new String(arr));
            arr[i] = original; // restore for next wheel
        }
        return res;
    }

    public static void main(String[] args) {
        OpenTheLock s = new OpenTheLock();
        System.out.println(s.openLock(
                new String[]{"0201","0101","0102","1212","2002"}, "0202")); // 6
        System.out.println(s.openLock(
                new String[]{"8888"}, "0009"));                              // 1
        System.out.println(s.openLock(
                new String[]{"0000"}, "8888"));                              // -1
    }
}

/* COMPLEXITY: Time O(10^4 * 8) states/edges, Space O(10^4).
   TIPS/GOTCHAS: BFS for minimum moves; pre-load deadends into visited so you never enter them.
   Handle the edge cases where "0000" is a deadend or already equals the target. */
