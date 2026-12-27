/*
Problem 54: Shifting Letters II  [Arrays & Hashing | Medium]
LeetCode: 2381 - https://leetcode.com/problems/shifting-letters-ii/

--- PROBLEM STATEMENT ---
You are given a string s of lowercase English letters and a 2D array shifts where
shifts[i] = [start, end, direction]. For each shift, shift every character in
s[start..end] (inclusive) by one position: forward (z wraps to a) if direction == 1,
backward (a wraps to z) if direction == 0. Return the final string after applying
all shifts in order (the net effect is order-independent).

Constraints:
  1 <= s.length, shifts.length <= 5 * 10^4
  shifts[i].length == 3
  0 <= start <= end < s.length
  0 <= direction <= 1
  s consists of lowercase English letters.

Example:
  Input:  s = "abc", shifts = [[0,1,0],[1,2,1],[0,2,1]]
  Output: "ace"
  (Net shift per index: idx0 = -1+1 = 0; idx1 = -1+1+1 = +1; idx2 = +1+1 = +2
   -> 'a'+0='a', 'b'+1='c', 'c'+2='e' -> "ace")

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each shift [start,end,dir], loop over every index in [start,end] and apply
+1 or -1 mod 26 to that character. With up to 5*10^4 shifts each spanning up to
5*10^4 characters, this is O(shifts * n) ~ 2.5*10^9 operations in the worst
case, which is too slow. The wasted work is re-touching the same indices over
and over for overlapping ranges.

--- OPTIMAL (how I'd explain it in an interview) ---
Use a difference array. For each shift convert direction to +1 or -1 and record
diff[start] += val and diff[end+1] -= val. After processing all shifts, take a
prefix sum over diff to get the net shift at each index in one pass. Finally
apply each net shift modulo 26 to the corresponding character (normalizing
negatives with ((x % 26) + 26) % 26). This is O(n + shifts) time.
*/

class ShiftingLettersII {

    public String shiftingLetters(String s, int[][] shifts) {
        int n = s.length();
        // diff array sized n+1 so end+1 is always a valid index.
        int[] diff = new int[n + 1];

        // Record each range update in O(1) using the difference-array trick.
        for (int[] sh : shifts) {
            int start = sh[0], end = sh[1];
            int val = (sh[2] == 1) ? 1 : -1; // forward = +1, backward = -1
            diff[start] += val;
            diff[end + 1] -= val;
        }

        char[] res = s.toCharArray();
        int net = 0;                         // running net shift (prefix sum of diff)
        for (int i = 0; i < n; i++) {
            net += diff[i];
            // Normalize the (possibly negative) shift into 0..25.
            int shift = ((net % 26) + 26) % 26;
            res[i] = (char) ('a' + (res[i] - 'a' + shift) % 26);
        }
        return new String(res);
    }

    public static void main(String[] args) {
        ShiftingLettersII sol = new ShiftingLettersII();
        System.out.println(sol.shiftingLetters("abc", new int[][]{{0, 1, 0}, {1, 2, 1}, {0, 2, 1}})); // ace
        System.out.println(sol.shiftingLetters("dztz", new int[][]{{0, 0, 0}, {1, 1, 1}})); // catz
    }
}

/* COMPLEXITY: Time O(n + shifts), Space O(n).
   TIPS/GOTCHAS: Classic difference-array + prefix-sum pattern; normalize negative shifts with ((x % 26) + 26) % 26 before applying. */
