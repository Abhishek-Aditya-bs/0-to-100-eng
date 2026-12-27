/*
Problem 22: Minimum Number of Pushes to Type Word II  [Greedy | Medium]
LeetCode: 3016 - https://leetcode.com/problems/minimum-number-of-pushes-to-type-word-ii/

--- PROBLEM STATEMENT ---
You are given a string word of lowercase English letters. A phone keypad has keys 2..9 (8 keys)
that can be remapped to distinct collections of letters. If a key is mapped to letters
[l1, l2, l3, ...], then typing l1 costs 1 push, l2 costs 2 pushes, l3 costs 3 pushes, etc.
Each letter must be assigned to exactly one key. Keys 1, *, #, 0 hold no letters. Return the
minimum total number of pushes needed to type word after an optimal remapping.

Constraints: 1 <= word.length <= 10^5; word contains only lowercase English letters.

Example:
  Input:  word = "aabbccddeeffgghhiiiiii"
  Output: 24

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive approach would try every way to partition the (up to 26) distinct letters across the
8 keys and into push-slots, computing the cost for each arrangement and keeping the minimum.
The number of assignments is exponential in the number of distinct letters, so this is far too
slow even though there are at most 26 letters - it's combinatorial blowup we want to avoid.

--- OPTIMAL (how I'd explain it in an interview) ---
Only the frequency of each letter matters, not its identity. The cost of placing a letter is
(slot tier) * (its frequency), where the first 8 letters cost 1 push each, the next 8 cost 2,
the next 8 cost 3, and so on (since there are 8 keys). To minimize total pushes greedily, give
the cheapest tier (1 push) to the highest-frequency letters. So: count frequencies, sort
descending, and assign tier = (rank / 8) + 1. Total = sum of freq * tier. This is O(n) to count
plus O(1) to sort the fixed 26 buckets.
*/

import java.util.Arrays;

class MinimumNumberOfPushesToTypeWordII {
    public int minimumPushes(String word) {
        int[] freq = new int[26];                    // frequency of each letter
        for (int i = 0; i < word.length(); i++) {
            freq[word.charAt(i) - 'a']++;
        }
        // Sort frequencies; we want them in descending order to assign highest freq to tier 1.
        Arrays.sort(freq);                           // ascending
        int total = 0;
        // Walk from the largest frequency downward; rank 0..7 -> tier 1, 8..15 -> tier 2, ...
        for (int rank = 0; rank < 26; rank++) {
            int f = freq[25 - rank];                 // descending access
            if (f == 0) break;                       // remaining letters unused
            int tier = rank / 8 + 1;                 // 8 keys per tier
            total += f * tier;
        }
        return total;
    }

    public static void main(String[] args) {
        MinimumNumberOfPushesToTypeWordII s = new MinimumNumberOfPushesToTypeWordII();
        System.out.println(s.minimumPushes("abcde"));                    // 5
        System.out.println(s.minimumPushes("xyzxyzxyzxyz"));             // 12
        System.out.println(s.minimumPushes("aabbccddeeffgghhiiiiii"));   // 24
    }
}

/* COMPLEXITY: Time O(n + 26 log 26) = O(n), Space O(1) (fixed 26 buckets).
   TIPS/GOTCHAS: Letter identity is irrelevant - only counts matter. 8 keys per tier is the
   magic number; tier = rank/8 + 1. */
