/*
Problem 17: Minimum Number of Changes to Make Binary String Beautiful  [Greedy | Medium]
LeetCode: 2914 - https://leetcode.com/problems/minimum-number-of-changes-to-make-binary-string-beautiful/

--- PROBLEM STATEMENT ---
You are given a 0-indexed binary string s of even length. A string is beautiful if it can be partitioned
into one or more substrings such that each substring has even length and contains only 1's or only 0's.
You may change any character to '0' or '1'. Return the minimum number of changes needed to make s beautiful.
Constraints: 2 <= s.length <= 10^5, s has even length, s[i] is '0' or '1'.
Example: Input s = "1001"  Output: 2  (change to "1100" = "11" + "00").
Example: Input s = "0000"  Output: 0.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Enumerate the possible even-length partitions and, for each, compute the changes needed so every block is
uniform, taking the minimum. The number of even-length partitions of a length-n string is exponential, and
evaluating each costs O(n), so brute force is far too slow. Even restricting to "split into blocks" the
partition space blows up, making this approach impractical for n up to 10^5.

--- OPTIMAL (how I'd explain it in an interview) ---
Key observation: any beautiful string can always be re-partitioned into blocks of size exactly 2, because
every even-length uniform block is just a concatenation of equal pairs. So beauty reduces to: every adjacent
pair s[2i], s[2i+1] must be equal. Scan the string two characters at a time; whenever a pair differs, one
change fixes it. Sum these mismatches. The pairs are independent, so this greedy per-pair count is optimal.
Time O(n), space O(1).
*/

class MinimumNumberOfChangesToMakeBinaryStringBeautiful {
    public int minChanges(String s) {
        int changes = 0;
        // a beautiful string is equivalent to every length-2 pair being uniform
        for (int i = 0; i < s.length(); i += 2) {
            if (s.charAt(i) != s.charAt(i + 1)) changes++; // one flip makes this pair uniform
        }
        return changes;
    }

    public static void main(String[] args) {
        MinimumNumberOfChangesToMakeBinaryStringBeautiful s = new MinimumNumberOfChangesToMakeBinaryStringBeautiful();
        System.out.println(s.minChanges("1001")); // 2
        System.out.println(s.minChanges("10"));   // 1
        System.out.println(s.minChanges("0000")); // 0
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: The leap is realizing any even block decomposes into pairs, so you only ever check pairs.
   Step by 2 and compare i with i+1; the even-length guarantee means no leftover character. */
