/*
Problem 09: Find All People With Secret  [Graphs | Hard]
LeetCode: 2092 - https://leetcode.com/problems/find-all-people-with-secret/

--- PROBLEM STATEMENT ---
There are n people labeled 0..n-1. Person 0 has a secret and initially shares it
with person firstPerson. You are given meetings where meetings[i] = [x, y, time]
means persons x and y meet at the given time. In a meeting, if either person knows
the secret, both know it afterward; secrets spread instantly within a single time
step, so people meeting at the same time can chain the secret among themselves.
After all meetings, return a list of all people who know the secret, in any order.

Constraints: 2 <= n <= 10^5; 1 <= meetings.length <= 10^5; meetings[i].length == 3;
0 <= x != y < n; 1 <= time <= 10^5; firstPerson != 0 or == ... (0 <= firstPerson < n).

Example:
  Input:  n = 6, meetings = [[1,2,5],[2,3,8],[1,5,10]], firstPerson = 1
  Output: [0,1,2,3,5]
  0 and 1 know it at start; at t=5, 1 tells 2; at t=8, 2 tells 3; at t=10, 1 tells
  5. Person 4 never learns it.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Repeatedly sweep all meetings in time order and propagate the secret, looping the
entire meeting list until no new person learns it (a fixed-point). Each full sweep
is O(m) and you may need up to O(n) sweeps, giving O(n*m) worst case which is too
slow for 10^5 meetings. Space is O(n). The issue is that within one timestamp,
mutual sharing can cascade and a single pass misses chains.

--- OPTIMAL (how I'd explain it in an interview) ---
Sort meetings by time and process all meetings sharing the same timestamp together.
For each timestamp group, build a temporary Union-Find over just the people in that
group, unioning each meeting pair. Then, for everyone in the group, if their set is
connected to a secret-holder, mark the whole set as knowing; otherwise (no holder
in their set) RESET those people back to "unknown" so a later timestamp can re-use
them cleanly. Use a global "knows secret" array seeded with 0 and firstPerson.
This is O(m log m + m * alpha(n)).
*/

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

class FindAllPeopleWithSecret {
    private int[] parent;

    private int find(int x) {
        while (parent[x] != x) { parent[x] = parent[parent[x]]; x = parent[x]; }
        return x;
    }

    private void union(int a, int b) {
        int ra = find(a), rb = find(b);
        if (ra != rb) parent[ra] = rb;
    }

    public List<Integer> findAllPeople(int n, int[][] meetings, int firstPerson) {
        boolean[] knows = new boolean[n];
        knows[0] = true;
        knows[firstPerson] = true;

        parent = new int[n];
        for (int i = 0; i < n; i++) parent[i] = i;

        // Sort meetings by time so equal-time meetings group together.
        Arrays.sort(meetings, (a, b) -> Integer.compare(a[2], b[2]));

        int m = meetings.length;
        int i = 0;
        while (i < m) {
            int t = meetings[i][2];
            List<Integer> people = new ArrayList<>();
            int j = i;
            // Union everyone meeting at this same timestamp.
            while (j < m && meetings[j][2] == t) {
                int x = meetings[j][0], y = meetings[j][1];
                union(x, y);
                people.add(x);
                people.add(y);
                j++;
            }
            // A group (by DSU root) knows the secret iff ANY of its members already
            // knew it before this batch. First find which roots are "informed".
            java.util.Set<Integer> informedRoots = new java.util.HashSet<>();
            for (int p : people) {
                if (knows[p]) informedRoots.add(find(p));
            }
            // Propagate the secret to every member whose root is informed.
            for (int p : people) {
                if (informedRoots.contains(find(p))) knows[p] = true;
            }
            // Reset people who did NOT learn it, so later meetings don't wrongly
            // connect through this stale union structure.
            for (int p : people) {
                if (!knows[p]) parent[p] = p;
            }
            i = j;
        }

        List<Integer> result = new ArrayList<>();
        for (int p = 0; p < n; p++) if (knows[p]) result.add(p);
        return result;
    }

    public static void main(String[] args) {
        FindAllPeopleWithSecret sol = new FindAllPeopleWithSecret();
        int[][] meetings = {{1, 2, 5}, {2, 3, 8}, {1, 5, 10}};
        System.out.println(sol.findAllPeople(6, meetings, 1)); // [0, 1, 2, 3, 5]

        int[][] meetings2 = {{3, 1, 3}, {1, 2, 2}, {0, 3, 3}};
        System.out.println(new FindAllPeopleWithSecret().findAllPeople(5, meetings2, 3)); // [0, 1, 3]
    }
}

/* COMPLEXITY: Time O(m log m + m * alpha(n)), Space O(n).
   TIPS/GOTCHAS: Process meetings in time batches; within a batch, knowledge of the
   secret must propagate to a whole connected group via the root, and people whose
   group has no secret-holder MUST be reset (detached) so a later meeting isn't
   wrongly connected to them. */
