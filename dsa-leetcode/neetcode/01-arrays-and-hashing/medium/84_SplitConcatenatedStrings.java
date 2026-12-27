/*
Problem 84: Split Concatenated Strings  [Arrays & Hashing | Medium]
LeetCode: 555 - https://leetcode.com/problems/split-concatenated-strings/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
You are given an array of strings `strs`. Concatenate them into a LOOP in the given order, where you
may independently reverse each string or leave it as-is. Then cut the loop at exactly one breakpoint,
turning the loop into a regular (linear) string starting at the cut. Among all possible loops AND all
possible cut points, return the LEXICOGRAPHICALLY LARGEST resulting string.
Constraints: 1 <= strs.length <= ~1000; each string has lowercase letters; total length <= ~1000.

Worked example:
  Input: strs = ["abc","xyz"]
  Output: "zyxcba"
  Explanation: possible loops include -abcxyz-, -abczyx-, -cbaxyz-, -cbazyx-; the best cut gives "zyxcba".

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For every string choose original or reversed (2^n combinations), concatenate into a loop, then for
each combination try cutting at each of the total-length positions, building the rotated string and
comparing lexicographically. This explores 2^n orientations times O(total length) cut points times
O(total length) string construction, which is exponential and infeasible for non-trivial inputs.

--- OPTIMAL (how I'd explain it in an interview) ---
Key insight: only the string CONTAINING the cut matters for orientation; every OTHER string should be
in whichever form (original or reversed) is lexicographically larger, since those bodies are fixed
once the cut string is chosen. So first replace each string by max(s, reverse(s)). Then for each
string i and each of its two orientations (and each character position p within it as the starting
cut point), build a candidate: the suffix of string i starting at p, then all subsequent maximized
strings in order wrapping around, then all prior maximized strings, then the prefix of string i up to
p. Track the maximum candidate. This is O(n * L) candidates each of O(total) length to build/compare.
*/

class SplitConcatenatedStrings {

    public String splitLoopedString(String[] strs) {
        int n = strs.length;

        // Step 1: replace each string by the lexicographically larger of itself and its reverse.
        for (int i = 0; i < n; i++) {
            String rev = new StringBuilder(strs[i]).reverse().toString();
            if (rev.compareTo(strs[i]) > 0) strs[i] = rev;
        }

        String best = "";

        // Step 2: the cut lies inside some string i; try both orientations of that one string.
        for (int i = 0; i < n; i++) {
            String original = strs[i];
            String reversed = new StringBuilder(original).reverse().toString();

            for (String mid : new String[]{original, reversed}) {
                // Try every position p in `mid` as the start of the linear string.
                for (int p = 0; p < mid.length(); p++) {
                    // Candidate = mid[p..] + strs[i+1..n-1] + strs[0..i-1] + mid[0..p)
                    StringBuilder sb = new StringBuilder();
                    sb.append(mid.substring(p));           // tail of the cut string
                    for (int k = i + 1; k < n; k++) sb.append(strs[k]); // wrap forward
                    for (int k = 0; k < i; k++) sb.append(strs[k]);     // continue around
                    sb.append(mid.substring(0, p));        // head of the cut string

                    String cand = sb.toString();
                    if (cand.compareTo(best) > 0) best = cand; // keep lexicographically largest
                }
            }
        }
        return best;
    }

    public static void main(String[] args) {
        SplitConcatenatedStrings sol = new SplitConcatenatedStrings();
        System.out.println(sol.splitLoopedString(new String[]{"abc", "xyz"})); // zyxcba
        System.out.println(sol.splitLoopedString(new String[]{"abc"}));        // cba
    }
}

/* COMPLEXITY: Time O(n * L) candidate starts, each building an O(total) string -> O(total^2) overall; Space O(total).
   TIPS/GOTCHAS: Pre-maximize every string to max(s, reverse(s)) so only the cut string needs its orientation
   varied. Remember to try BOTH orientations of the cut string, and the candidate wraps: tail of cut + rest of
   array (forward, wrapping) + head of cut. An empty result string is a safe lexicographic minimum to start from. */
