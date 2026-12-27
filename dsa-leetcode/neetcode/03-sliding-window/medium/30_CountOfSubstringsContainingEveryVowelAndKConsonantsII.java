/*
Problem 30: Count of Substrings Containing Every Vowel and K Consonants II  [Sliding Window | Medium]
LeetCode: 3306 - https://leetcode.com/problems/count-of-substrings-containing-every-vowel-and-k-consonants-ii/

--- PROBLEM STATEMENT ---
You are given a string word and a non-negative integer k. Return the total number of substrings of
word that contain every vowel ('a','e','i','o','u') at least once and exactly k consonants.

Constraints: 5 <= word.length <= 2*10^5, word consists only of lowercase English letters,
0 <= k <= word.length - 5.

Example:
  Input: word = "ieaouqqieaouqq", k = 1
  Output: 3
  Explanation: The qualifying substrings are word[0..5] = "ieaouq", word[6..11] = "qieaou", and
  word[7..12] = "ieaouq".

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Enumerate all O(n^2) substrings; for each, scan to verify it contains all five vowels at least
once and counts exactly k consonants. Verifying is O(n) per substring (or O(1) with prefix data),
so naively O(n^3) and at best O(n^2). With n up to 2*10^5 this is far too slow.

--- OPTIMAL (how I'd explain it in an interview) ---
Use the "exactly k = atLeast(k) - atLeast(k+1)" decomposition. I write a helper atLeast(m) that
counts substrings containing all five vowels and at least m consonants. With a sliding window I
track vowel frequencies and a consonant count; once the window is "complete" (all 5 vowels present
and >= m consonants) I shrink from the left as far as possible while staying complete. After
shrinking, every substring that starts at or before the current left and ends at right is also
valid, contributing (left) such substrings — so I add `left` to the count. The final answer is
atLeast(k) - atLeast(k+1). O(n) time, O(1) space.
*/

class CountOfSubstringsContainingEveryVowelAndKConsonantsII {

    private static boolean isVowel(char c) {
        return c == 'a' || c == 'e' || c == 'i' || c == 'o' || c == 'u';
    }

    // Count substrings with all 5 vowels and AT LEAST m consonants.
    private static long atLeast(String word, int m) {
        int[] vowel = new int[128];        // counts of a,e,i,o,u in the window
        int distinctVowels = 0, consonants = 0;
        long count = 0;
        int left = 0;
        for (int right = 0; right < word.length(); right++) {
            char c = word.charAt(right);
            if (isVowel(c)) {
                if (vowel[c]++ == 0) distinctVowels++;   // newly added vowel type
            } else {
                consonants++;
            }
            // shrink while window still complete; left then marks # of valid starts
            while (distinctVowels == 5 && consonants >= m) {
                char lc = word.charAt(left);
                if (isVowel(lc)) {
                    if (--vowel[lc] == 0) distinctVowels--;
                } else {
                    consonants--;
                }
                left++;
            }
            // every start index in [0, left-1] forms a valid substring ending at right
            count += left;
        }
        return count;
    }

    public static long countOfSubstrings(String word, int k) {
        // exactly k consonants = (at least k) - (at least k+1)
        return atLeast(word, k) - atLeast(word, k + 1);
    }

    public static void main(String[] args) {
        System.out.println(countOfSubstrings("ieaouqqieaouqq", 1)); // expect 3
        System.out.println(countOfSubstrings("aeiou", 0));          // expect 1
    }
}

/* COMPLEXITY: Time O(n), Space O(1) (fixed 128-size array).
   TIPS/GOTCHAS: The atLeast(k)-atLeast(k+1) trick converts "exactly k" into two monotone counts.
   After shrinking maximally, `left` equals the number of valid starting positions for that right. */
