/*
Problem 09: Longest Repeating Character Replacement  [Sliding Window | Medium]
LeetCode: 424 - https://leetcode.com/problems/longest-repeating-character-replacement/

--- PROBLEM STATEMENT ---
You are given a string s and an integer k. You can choose any character of the string and change
it to any other uppercase English character. You can perform this operation at most k times.
Return the length of the longest substring containing the same letter you can get after performing
the above operations.

Constraints:
  1 <= s.length <= 10^5
  s consists of only uppercase English letters.
  0 <= k <= s.length

Worked example:
  Input: s = "AABABBA", k = 1
  Output: 4
  Explanation: Replace one 'A' in "ABBA" (or one 'B') to make "BBBB"/"AABB"... e.g. "ABBA"->"BBBB",
  giving a substring of 4 equal letters.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Consider every substring (two nested loops). For each, count the most frequent character; the
number of changes needed to make the whole substring uniform is (length - maxFrequency). If that
is <= k, the substring is achievable, so update the answer. Counting frequencies per substring is
O(n) (or O(26) incrementally) over O(n^2) substrings, i.e. O(n^2) time—too slow for n up to 1e5.

--- OPTIMAL (how I'd explain it in an interview) ---
Slide a variable-size window keeping a 26-letter frequency array and the max single-letter count
seen in the window (maxCount). A window is valid when (windowLength - maxCount) <= k, meaning the
non-dominant letters can all be replaced within k operations. Expand right each step; if the
window becomes invalid, slide left by one (decrement the outgoing letter). We never need to shrink
more than one step because we only ever grow the answer, so the window length is monotonic. The
final window size is the answer. O(n) time, O(1) space.
*/

class LongestRepeatingCharacterReplacement {

    public int characterReplacement(String s, int k) {
        int[] freq = new int[26]; // counts of each uppercase letter in the window
        int left = 0;
        int maxCount = 0; // highest single-letter frequency seen in any window so far
        int best = 0;

        for (int right = 0; right < s.length(); right++) {
            int idx = s.charAt(right) - 'A';
            freq[idx]++;
            maxCount = Math.max(maxCount, freq[idx]); // dominant letter count in this window

            // (windowLength - maxCount) = chars we'd have to replace. If it exceeds k, the window
            // is invalid: slide left by one to restore validity.
            int windowLen = right - left + 1;
            if (windowLen - maxCount > k) {
                freq[s.charAt(left) - 'A']--; // drop the leftmost char
                left++;
            }

            // Window length never shrinks (only stalls), so its current size is a valid candidate.
            best = Math.max(best, right - left + 1);
        }

        return best;
    }

    public static void main(String[] args) {
        LongestRepeatingCharacterReplacement sol = new LongestRepeatingCharacterReplacement();
        System.out.println(sol.characterReplacement("AABABBA", 1)); // 4
        System.out.println(sol.characterReplacement("ABAB", 2));    // 4
    }
}

/* COMPLEXITY: Time O(n), Space O(1) (26-slot array).
   TIPS/GOTCHAS: maxCount is never decreased—this is fine because the answer is monotonic; we slide left at most one step per expansion (no while loop needed). */
