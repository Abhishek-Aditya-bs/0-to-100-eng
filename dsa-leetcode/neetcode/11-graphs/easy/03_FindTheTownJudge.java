/*
Problem 03: Find the Town Judge  [Graphs | Easy]
LeetCode: 997 - https://leetcode.com/problems/find-the-town-judge/

--- PROBLEM STATEMENT ---
In a town there are n people labeled from 1 to n. There is a rumor that one of them is secretly the
town judge. If the town judge exists, then:
  1. The town judge trusts nobody.
  2. Everybody (except the town judge) trusts the town judge.
  3. There is exactly one person that satisfies properties 1 and 2.
You are given an array `trust` where trust[i] = [a, b] means person a trusts person b. Return the label
of the town judge if one exists and can be identified, otherwise return -1.

Constraints:
- 1 <= n <= 1000, 0 <= trust.length <= 10^4
- trust[i].length == 2, all trust pairs are unique, a != b, 1 <= a, b <= n.

Example:
Input: n = 3, trust = [[1,3],[2,3]]
Output: 3
Explanation: Person 3 is trusted by everyone else and trusts no one -> the judge.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach treats it as a directed graph and, for each candidate person from 1 to n, scans the
whole trust list to verify they trust nobody (out-degree 0) and that all other n-1 people trust them
(in-degree n-1). Checking every candidate against the full list is O(n * trust) time, which is wasteful
because each edge only needs to be examined once to derive both degree facts.

--- OPTIMAL (how I'd explain it in an interview) ---
The judge is precisely the node with in-degree n-1 and out-degree 0. I keep a single net "score" per
person: for each edge [a, b], person a loses a point (a trusts someone, so a can't be judge) and person
b gains a point (b is trusted). After processing all edges, the judge — if it exists — is the unique
person whose score equals n-1, because they were trusted by all n-1 others and never trusted anyone. I
scan persons 1..n once and return the one with score n-1, else -1. One pass over edges plus one over
people: O(n + E) time, O(n) space.
*/

class FindTheTownJudge {

    public int findJudge(int n, int[][] trust) {
        // score[i] = (times i is trusted) - (times i trusts someone)
        int[] score = new int[n + 1]; // 1-indexed

        for (int[] t : trust) {
            int a = t[0]; // a trusts b
            int b = t[1];
            score[a]--; // a trusts someone -> a cannot be the judge
            score[b]++; // b is trusted by a
        }

        // the judge is trusted by everyone (n-1) and trusts no one -> net score n-1
        for (int person = 1; person <= n; person++) {
            if (score[person] == n - 1) {
                return person;
            }
        }
        return -1;
    }

    public static void main(String[] args) {
        FindTheTownJudge sol = new FindTheTownJudge();

        System.out.println("Example 1: " + sol.findJudge(2, new int[][]{{1, 2}})); // 2
        System.out.println("Example 2: " + sol.findJudge(3, new int[][]{{1, 3}, {2, 3}})); // 3
        System.out.println("Example 3: " + sol.findJudge(3,
                new int[][]{{1, 3}, {2, 3}, {3, 1}})); // -1 (judge 3 trusts someone)
    }
}

/* COMPLEXITY: Time O(n + E) where E = trust.length, Space O(n).
   TIPS/GOTCHAS: Edge case n == 1 with empty trust returns 1 (score 0 == n-1). The net-score trick
   works because only the judge can hit exactly n-1 (trusted by all, trusts none). */
