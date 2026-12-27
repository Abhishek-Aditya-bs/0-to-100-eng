/*
Problem 30: Android Unlock Patterns  [Backtracking | Medium]
LeetCode: 351 - https://leetcode.com/problems/android-unlock-patterns/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Android devices have a 3x3 dot grid (dots numbered 1..9). Users set an unlock
pattern by connecting dots in a sequence subject to rules:
  - All dots in the sequence are distinct.
  - If the line connecting two consecutive dots passes through the center of any
    OTHER dot, that other dot must have been previously visited (selected) in the
    sequence.
Given two integers m and n, return the number of unlock patterns of the device
that use AT LEAST m and AT MOST n dots.

Constraints:
  - 1 <= m <= n <= 9

Example:
  Input:  m = 1, n = 1
  Output: 9
  Explanation: Any single dot is a valid 1-dot pattern, so there are 9.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach enumerates every permutation of subsets of the 9 dots whose
length is between m and n, and for each ordered sequence verifies the "skip"
rule for every consecutive pair. The number of ordered sequences up to length 9
is sum of permutations P(9,k), which is large (~986,409), and validating each
sequence repeatedly checks the same prefixes. Time is roughly O(9! * 9) — works
but redundant.

--- OPTIMAL (how I'd explain it in an interview) ---
Backtracking DFS from each starting dot, marking dots visited. Precompute a
"through" table: through[a][b] = the dot that lies between a and b if they are
collinear with a gap (e.g. 1->3 passes through 2, 1->9 through 5), else 0. A move
a->b is legal if b is unvisited AND (through[a][b]==0 OR through[a][b] is already
visited). Count a pattern each time the current length is within [m, n]. Symmetry
optimization: positions 1,3,7,9 are equivalent (corners), 2,4,6,8 are equivalent
(edges), so compute counts from one corner, one edge, and the center, then
combine as corner*4 + edge*4 + center. This cuts the work ~3x.
*/

class AndroidUnlockPatterns {

    private int[][] through = new int[10][10]; // dot lying between two dots, 0 if none

    public int numberOfPatterns(int m, int n) {
        // Precompute the "skip-over" dots for collinear pairs.
        through[1][3] = through[3][1] = 2;
        through[4][6] = through[6][4] = 5;
        through[7][9] = through[9][7] = 8;
        through[1][7] = through[7][1] = 4;
        through[2][8] = through[8][2] = 5;
        through[3][9] = through[9][3] = 6;
        through[1][9] = through[9][1] = 5;
        through[3][7] = through[7][3] = 5;

        boolean[] visited = new boolean[10];

        // Symmetry: a corner (1), an edge (2), and the center (5) each represent a class.
        visited[1] = true;
        int corner = dfs(1, 1, m, n, visited);
        visited[1] = false;

        visited[2] = true;
        int edge = dfs(2, 1, m, n, visited);
        visited[2] = false;

        visited[5] = true;
        int center = dfs(5, 1, m, n, visited);
        visited[5] = false;

        // 4 corners + 4 edges + 1 center.
        return corner * 4 + edge * 4 + center;
    }

    // last = last dot placed; len = current pattern length.
    private int dfs(int last, int len, int m, int n, boolean[] visited) {
        int count = 0;
        // Count this pattern if its length is within the allowed range.
        if (len >= m && len <= n) count++;
        // No point extending beyond n.
        if (len == n) return count;

        for (int next = 1; next <= 9; next++) {
            if (visited[next]) continue;
            int mid = through[last][next];
            // Legal if there is no dot in between, or that in-between dot is visited.
            if (mid == 0 || visited[mid]) {
                visited[next] = true;
                count += dfs(next, len + 1, m, n, visited);
                visited[next] = false; // undo
            }
        }
        return count;
    }

    public static void main(String[] args) {
        AndroidUnlockPatterns sol = new AndroidUnlockPatterns();
        System.out.println(sol.numberOfPatterns(1, 1)); // 9
        System.out.println(sol.numberOfPatterns(1, 2)); // 65
    }
}

/* COMPLEXITY: Time O(n!) worst case over the 9 dots (small, fixed grid),
   Space O(9) for visited + recursion depth.
   TIPS/GOTCHAS: The "through" table is the crux — a jump is only legal if the
   skipped dot is already visited. Use corner/edge/center symmetry for ~3x speed. */
