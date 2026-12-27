/*
Problem 17: Find the Longest Substring Containing Vowels in Even Counts  [Bit Manipulation | Medium]
LeetCode: 1371 - https://leetcode.com/problems/find-the-longest-substring-containing-vowels-in-even-counts/

--- PROBLEM STATEMENT ---
Given a string s, return the length of the longest substring containing each of the five vowels
(a, e, i, o, u) an EVEN number of times (zero counts as even). Consonants are unconstrained.
Constraints: 1 <= s.length <= 5 * 10^5, s consists of lowercase English letters.
Example: s = "eleetminicoworoep" -> Output 13.
  The substring "leetminicowor" has e:2, o:2, all others 0 -> all even, length 13.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Check every substring: maintain vowel counts and verify all five are even, tracking the longest
that qualifies. Even with incremental counts as you extend the right end, you still iterate over
all O(n^2) substrings. For n up to 5e5 this is ~2.5e11 operations — far too slow.

--- OPTIMAL (how I'd explain it in an interview) ---
Only the PARITY (odd/even) of each vowel matters, and there are just 5 vowels, so the parity
state is a 5-bit mask (32 possible states). A substring (i, j] has all vowels even iff the prefix
parity at i equals the prefix parity at j (the differing bits cancel). So compute a running mask,
flipping the relevant bit on each vowel, and record the FIRST index at which each mask value
appears. When the same mask recurs at index j, the substring strictly after the first occurrence
has all-even vowels; update the best length. One pass with a size-32 first-seen array: O(n), O(1).
*/

class FindTheLongestSubstringContainingVowelsInEvenCounts {

    public int findTheLongestSubstring(String s) {
        // first[mask] = earliest prefix index where parity == mask. Start state (empty prefix)
        // has mask 0 seen "before" index 0, so initialize first[0] = 0 and others to -1.
        int[] first = new int[32];
        for (int i = 0; i < 32; i++) first[i] = -2; // sentinel: not seen
        first[0] = -1; // empty prefix corresponds to position before index 0

        int mask = 0;
        int best = 0;

        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            // Flip the parity bit for the vowel encountered (consonants don't change mask).
            switch (c) {
                case 'a': mask ^= 1; break;
                case 'e': mask ^= 2; break;
                case 'i': mask ^= 4; break;
                case 'o': mask ^= 8; break;
                case 'u': mask ^= 16; break;
                default: break; // consonant
            }

            if (first[mask] != -2) {
                // Same parity seen earlier => the in-between substring has all even vowels.
                best = Math.max(best, i - first[mask]);
            } else {
                // First time this parity occurs: remember earliest index.
                first[mask] = i;
            }
        }
        return best;
    }

    public static void main(String[] args) {
        FindTheLongestSubstringContainingVowelsInEvenCounts s =
                new FindTheLongestSubstringContainingVowelsInEvenCounts();
        System.out.println(s.findTheLongestSubstring("eleetminicoworoep")); // expected 13
        System.out.println(s.findTheLongestSubstring("leetcode"));          // expected 2 (ee)
    }
}

/* COMPLEXITY: Time O(n), Space O(1) (fixed 32-slot table).
   TIPS/GOTCHAS: Track parity, not counts. Store the FIRST occurrence of each mask to maximize
   length. The empty-prefix mask 0 must be seeded at index -1 so prefixes that return to all-even
   count from the very start. */
