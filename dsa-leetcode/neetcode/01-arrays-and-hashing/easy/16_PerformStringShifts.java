/*
Problem 16: Perform String Shifts  [Arrays & Hashing | Easy]
LeetCode: 1427 - https://leetcode.com/problems/perform-string-shifts/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
You are given a string s of lowercase letters and a 2D array shift where each
shift[i] = [direction, amount]:
  - direction == 0 means LEFT shift, direction == 1 means RIGHT shift.
  - A left shift by 1 removes the first char and appends it to the end.
  - A right shift by 1 removes the last char and prepends it to the front.
Apply all shifts in order and return the final string.

Constraints:
- 1 <= s.length <= 100; s is lowercase letters.
- shift[i] = [direction, amount], direction in {0,1}, 0 <= amount <= 100.

Example:
  Input:  s = "abc", shift = [[0,1],[1,2]]
  Output: "cab"
  Explanation: [0,1] left by 1: "abc"->"bca". [1,2] right by 2: "bca"->"cab".

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Process each shift operation one rotation at a time: for a left shift repeat "move first
char to the end" amount times, for a right shift repeat "move last char to the front".
With k operations whose amounts sum to A on a string of length n, doing single rotations
costs roughly O(k * A * n) (each single rotation rebuilds an n-length string). That is
wasteful because many rotations cancel out and full cycles do nothing.

--- OPTIMAL (how I'd explain it in an interview) ---
All operations collapse into ONE net shift. Treat left as negative and right as positive,
sum every amount with its sign into a single net value, then take it modulo n (a full cycle
of n returns the original string). Normalize the net to a single equivalent RIGHT shift r
in [0, n). The result is the last r characters followed by the first n - r characters,
built in one O(n) string concatenation. This is O(k + n) time.
*/

class PerformStringShifts {
    public String stringShift(String s, int[][] shift) {
        int n = s.length();
        int net = 0; // positive = net right shift, negative = net left shift
        for (int[] op : shift) {
            // direction 1 (right) adds, direction 0 (left) subtracts.
            if (op[0] == 1) net += op[1];
            else net -= op[1];
        }

        // Reduce to an equivalent right shift in [0, n). Java % can be negative,
        // so add n and take mod again to normalize.
        int r = ((net % n) + n) % n;
        if (r == 0) return s; // net effect is a no-op

        // A right shift by r = last r chars moved to the front.
        return s.substring(n - r) + s.substring(0, n - r);
    }

    public static void main(String[] args) {
        PerformStringShifts sol = new PerformStringShifts();
        System.out.println(sol.stringShift("abc", new int[][]{{0, 1}, {1, 2}})); // "cab"
        System.out.println(sol.stringShift("abcdefg",
            new int[][]{{1, 1}, {1, 1}, {0, 2}, {1, 3}}));                       // "efgabcd"
    }
}

/* COMPLEXITY: Time O(k + n), Space O(n) for the result.  TIPS/GOTCHAS: Collapse all shifts
   into one net value, then normalize with ((net % n) + n) % n since Java mod can go negative. */
