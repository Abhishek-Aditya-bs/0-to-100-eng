/*
Problem 81: The Earliest Moment When Everyone Become Friends  [Arrays & Hashing | Medium]
LeetCode: 1101 - https://leetcode.com/problems/the-earliest-moment-when-everyone-become-friends/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
There are n people in a social group labeled 0..n-1. You are given logs where
logs[i] = [timestamp_i, x_i, y_i] meaning x_i and y_i become friends at time timestamp_i.
Friendship is symmetric and transitive (acquaintance): a is acquainted with b if a is friends
with b, or a is a friend of someone acquainted with b. Return the EARLIEST time at which every
person is acquainted with every other person. If it never happens, return -1.
Constraints: 2 <= n <= 100; 1 <= logs.length <= 10^4; timestamps are distinct ints; 0 <= x,y < n, x != y.

Worked example:
  Input: logs = [[20190101,0,1],[20190104,3,4],[20190107,2,3],[20190211,1,5],
                 [20190224,2,4],[20190301,0,3],[20190312,1,2],[20190322,4,5]], n = 6
  Output: 20190301   (after merging 0 and 3 at this time, all 6 belong to one group)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Sort logs by time. After applying each prefix of friendship events, run a BFS/DFS or repeatedly
flood-fill from person 0 to test whether all n people are reachable through the friendships seen so far.
The first timestamp at which everyone is reachable is the answer. Re-running a graph traversal of
O(n + edges) after each of the m events costs O(m * (n + m)), which is wasteful because we redo
connectivity work from scratch every time.

--- OPTIMAL (how I'd explain it in an interview) ---
This is a dynamic-connectivity problem, so use Union-Find (Disjoint Set Union). Sort the logs by
timestamp and process them chronologically, unioning the two people in each log. Maintain a count
of distinct components starting at n; each successful union decrements it. The moment the count hits
1, every person is in a single component, so return the current timestamp. If we exhaust all logs
without reaching one component, return -1. With path compression and union by rank, each operation
is near-O(1), so total cost is dominated by the sort: O(m log m).
*/

import java.util.Arrays;

class TheEarliestMomentWhenEveryoneBecomeFriends {

    // Disjoint Set Union with path compression + union by rank.
    static class DSU {
        int[] parent, rank;
        int components; // number of distinct groups

        DSU(int n) {
            parent = new int[n];
            rank = new int[n];
            components = n;
            for (int i = 0; i < n; i++) parent[i] = i; // each node is its own group
        }

        int find(int x) {
            while (parent[x] != x) {
                parent[x] = parent[parent[x]]; // path compression (halving)
                x = parent[x];
            }
            return x;
        }

        // returns true if two distinct groups were merged
        boolean union(int a, int b) {
            int ra = find(a), rb = find(b);
            if (ra == rb) return false;          // already connected, no merge
            if (rank[ra] < rank[rb]) { int t = ra; ra = rb; rb = t; } // attach smaller under larger
            parent[rb] = ra;
            if (rank[ra] == rank[rb]) rank[ra]++;
            components--;                         // one fewer group now
            return true;
        }
    }

    public int earliestAcq(int[][] logs, int n) {
        // Process events in chronological order so the first full-connection is the earliest.
        Arrays.sort(logs, (a, b) -> Integer.compare(a[0], b[0]));
        DSU dsu = new DSU(n);
        for (int[] log : logs) {
            dsu.union(log[1], log[2]);     // make the two people friends
            if (dsu.components == 1) {     // everyone is now in one acquaintance group
                return log[0];
            }
        }
        return -1; // never fully connected
    }

    public static void main(String[] args) {
        TheEarliestMomentWhenEveryoneBecomeFriends sol = new TheEarliestMomentWhenEveryoneBecomeFriends();

        int[][] logs1 = {
            {20190101, 0, 1}, {20190104, 3, 4}, {20190107, 2, 3}, {20190211, 1, 5},
            {20190224, 2, 4}, {20190301, 0, 3}, {20190312, 1, 2}, {20190322, 4, 5}
        };
        System.out.println(sol.earliestAcq(logs1, 6)); // 20190301

        int[][] logs2 = { {0, 2, 0}, {1, 0, 1}, {3, 0, 3}, {4, 1, 2}, {7, 3, 1} };
        System.out.println(sol.earliestAcq(logs2, 4)); // 3
    }
}

/* COMPLEXITY: Time O(m log m) for sorting (union ops near-O(1) with path compression + rank), Space O(n).
   TIPS/GOTCHAS: Start the component count at n and return as soon as it hits 1; remember timestamps may
   arrive unsorted, so sorting first is mandatory. Return -1 if loop ends with more than one component. */
