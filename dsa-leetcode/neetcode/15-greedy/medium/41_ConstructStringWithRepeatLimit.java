/*
Problem 41: Construct String With Repeat Limit  [Greedy | Medium]
LeetCode: 2182 - https://leetcode.com/problems/construct-string-with-repeat-limit/

--- PROBLEM STATEMENT ---
You are given a string `s` and an integer `repeatLimit`. Construct a NEW string `repeatLimitedString`
using the characters of `s` such that no single letter appears more than `repeatLimit` times in a
row (consecutively). You do not have to use all characters. Return the lexicographically LARGEST
such string you can build.
Constraints: 1 <= repeatLimit <= s.length <= 10^5, s consists of lowercase English letters.
Example: Input s = "cczazcc", repeatLimit = 3 -> Output "zzcccac".
  (counts: a=1, c=4, z=2. Largest: place z's (2, under limit), then c's but only 3 in a row, then
   we must break with the next-largest available 'a', then remaining c.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive idea is to repeatedly scan for the largest remaining character and append it, manually
checking the running consecutive count each time and falling back to the next character when the
limit is hit. Implemented poorly (re-scanning all 26 buckets and rebuilding state per character)
this drifts toward O(n * 26) which is fine, but a truly brute search over orderings is exponential
and infeasible. The key difficulty is correctly handling the "break the run" case.

--- OPTIMAL (how I'd explain it in an interview) ---
Greedily build the answer largest-first. Count each letter's frequency. Walk a pointer from 'z'
down to 'a'; for the current largest available letter, append up to repeatLimit copies. If that
letter still has more left (we hit the limit), we must insert exactly ONE copy of the next-largest
available letter to break the run, then continue with the big letter. If no smaller letter exists,
we stop. This is O(n) overall (each char appended once) and O(1) extra space (26-size count array).
*/

class ConstructStringWithRepeatLimit {
    static String repeatLimitedString(String s, int repeatLimit) {
        int[] cnt = new int[26];                 // frequency of each lowercase letter
        for (char c : s.toCharArray()) cnt[c - 'a']++;

        StringBuilder sb = new StringBuilder();
        int i = 25;                              // pointer to current largest available letter
        while (i >= 0) {
            if (cnt[i] == 0) { i--; continue; }  // skip exhausted letters

            int use = Math.min(cnt[i], repeatLimit); // append at most repeatLimit copies
            for (int k = 0; k < use; k++) sb.append((char) ('a' + i));
            cnt[i] -= use;

            if (cnt[i] == 0) { i--; continue; }  // this letter fully placed -> move down

            // We hit the repeat limit but more of letter i remains: find next-largest letter j < i
            int j = i - 1;
            while (j >= 0 && cnt[j] == 0) j--;
            if (j < 0) break;                    // nothing to break the run with -> stop
            sb.append((char) ('a' + j));         // insert exactly one to break the streak
            cnt[j]--;
            // loop continues: letter i is still the largest available, so we re-enter and add more
        }
        return sb.toString();
    }

    public static void main(String[] args) {
        System.out.println(repeatLimitedString("cczazcc", 3)); // zzcccac
        System.out.println(repeatLimitedString("aababab", 2)); // bbabaa
    }
}

/* COMPLEXITY: Time O(n + 26) = O(n), Space O(26) = O(1).
   TIPS/GOTCHAS: After hitting the limit you insert only ONE break char, not a full run; if no
   smaller char exists you must stop (can't legally place the rest). Letter i stays "largest"
   until its count is 0, so the outer while naturally resumes it. */
