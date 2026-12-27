/*
Problem 31: Maximum Difference Between Even and Odd Frequency I  [Arrays & Hashing | Easy]
LeetCode: 3442 - https://leetcode.com/problems/maximum-difference-between-even-and-odd-frequency-i/

--- PROBLEM STATEMENT ---
You are given a string s consisting of lowercase English letters. Your task is to
find the maximum difference diff = a1 - a2 between the frequency of characters a1
and a2 in the string such that:
- a1 has an ODD frequency in the string.
- a2 has an EVEN frequency in the string.
Return this maximum difference.

Constraints:
- 3 <= s.length <= 100
- s consists only of lowercase English letters.
- s contains at least one character with an odd frequency and one with an even frequency.

Example:
  Input:  s = "aaaaabbc"
  Output: 3      ('a' has odd freq 5, 'b' has even freq 2 => 5 - 2 = 3)
  Input:  s = "abcabcab"
  Output: 1      ('a' has odd freq 3, 'c' has even freq 2 => 3 - 2 = 1)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
After counting each letter's frequency, I could form every pair of characters,
keep only pairs where one count is odd and the other is even, and track the largest
(odd - even) difference. With only 26 letters that's at most 26*26 pairs, which is
trivially fast, but it computes redundant comparisons. Conceptually it's O(26^2)
work on top of the O(n) counting pass.

--- OPTIMAL (how I'd explain it in an interview) ---
The key insight is that to maximize (odd count - even count) I only need the single
LARGEST odd-frequency value and the single SMALLEST even-frequency value; all other
candidates are dominated. So I count frequencies once, then scan the 26 buckets to
find maxOdd (largest count that is odd, count > 0) and minEven (smallest positive
count that is even). The answer is maxOdd - minEven. This is O(n) plus O(26).
*/

class MaximumDifferenceBetweenEvenAndOddFrequencyI {
    public int maxDifference(String s) {
        // freq[c] = number of times letter ('a'+c) appears.
        int[] freq = new int[26];
        for (char ch : s.toCharArray()) {
            freq[ch - 'a']++;
        }

        int maxOdd = 0;             // largest odd frequency seen (>=1 guaranteed)
        int minEven = Integer.MAX_VALUE; // smallest positive even frequency seen

        for (int count : freq) {
            if (count == 0) continue;       // letter absent: not a candidate
            if (count % 2 == 1) {           // odd frequency
                maxOdd = Math.max(maxOdd, count);
            } else {                        // even (and positive) frequency
                minEven = Math.min(minEven, count);
            }
        }
        // Problem guarantees at least one odd and one even, so both are set.
        return maxOdd - minEven;
    }

    public static void main(String[] args) {
        MaximumDifferenceBetweenEvenAndOddFrequencyI sol =
                new MaximumDifferenceBetweenEvenAndOddFrequencyI();
        System.out.println(sol.maxDifference("aaaaabbc")); // 3
        System.out.println(sol.maxDifference("abcabcab")); // 1
    }
}

/* COMPLEXITY: Time O(n + 26) = O(n), Space O(26) = O(1).
   TIPS/GOTCHAS: Only positive counts qualify (frequency 0 is neither a valid odd nor even
   candidate); we want MAX odd but MIN even to maximize the difference. */
