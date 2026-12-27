/*
Problem 45: Find the Celebrity  [Graphs | Medium]
LeetCode: 277 - https://leetcode.com/problems/find-the-celebrity/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Suppose you are at a party with n people labeled 0..n-1, and among them there may be one
celebrity. A celebrity is defined as someone who:
  - is known by everybody else, AND
  - knows nobody else (themselves excluded).
You may only ask questions of the form: "Hi A, do you know B?" via a helper API
  boolean knows(int a, int b)
which returns whether person a knows person b. Implement int findCelebrity(int n) that returns
the label of the celebrity if one exists, otherwise -1. Minimize the number of calls to knows.
Constraints: 1 <= n <= 100; there is at most one celebrity.

Example:
Input: graph = [[1,1,0],[0,1,0],[1,1,1]]  (graph[i][j]==1 means i knows j)
Output: 1
Explanation: Person 1 is known by everyone (graph[0][1]=graph[2][1]=1) and knows no one else
  (graph[1][0]=graph[1][2]=0). So 1 is the celebrity.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each candidate person i, verify the two conditions directly: check that i knows nobody (n-1
calls) and that everybody knows i (n-1 calls). If a person passes both, return them. This costs
up to O(n) per person and O(n^2) calls to knows overall, with O(1) extra space. Correct but it
makes far more API calls than necessary.

--- OPTIMAL (how I'd explain it in an interview) ---
Two-pass elimination. PASS 1 finds a single candidate in n-1 calls: start candidate = 0 and for
each i from 1..n-1, if knows(candidate, i) then candidate must NOT be the celebrity (a celebrity
knows no one), so set candidate = i. After this sweep, the only possible celebrity is 'candidate'.
PASS 2 verifies: for every other i confirm knows(candidate,i) is false AND knows(i,candidate) is
true; if any check fails return -1, else return candidate. Total O(n) calls, O(1) space.
*/

class FindTheCelebrity {

    // --- knows() API harness for local testing ---
    // graph[i][j] == true means person i knows person j.
    private static boolean[][] graph;

    // The provided relation API (in the real problem this is given, not implemented by you).
    private boolean knows(int a, int b) {
        return graph[a][b];
    }

    public int findCelebrity(int n) {
        // PASS 1: narrow down to one candidate.
        int candidate = 0;
        for (int i = 1; i < n; i++) {
            // if candidate knows i, candidate can't be celeb -> i becomes new candidate
            if (knows(candidate, i)) {
                candidate = i;
            }
        }

        // PASS 2: verify the candidate against everyone else.
        for (int i = 0; i < n; i++) {
            if (i == candidate) continue;
            // celeb knows no one (knows(candidate,i) must be false)
            // and everyone knows celeb (knows(i,candidate) must be true)
            if (knows(candidate, i) || !knows(i, candidate)) {
                return -1;
            }
        }
        return candidate;
    }

    public static void main(String[] args) {
        FindTheCelebrity s = new FindTheCelebrity();

        graph = new boolean[][]{
                {true, true, false},
                {false, true, false},
                {true, true, true}
        };
        System.out.println(s.findCelebrity(3)); // 1

        graph = new boolean[][]{
                {true, false, true},
                {true, true, false},
                {false, true, true}
        };
        System.out.println(s.findCelebrity(3)); // -1 (no one qualifies)
    }
}

/* COMPLEXITY: Time O(n) knows() calls, Space O(1).
   TIPS/GOTCHAS: Pass 1 only ELIMINATES; you still must verify the survivor in pass 2 (both the
   "knows nobody" and "known by all" directions). A person is never asked if they know themselves. */
