/*
Problem 57: Optimal Partition of String  [Arrays & Hashing | Medium]
LeetCode: 2405 - https://leetcode.com/problems/optimal-partition-of-string/

--- PROBLEM STATEMENT ---
Given a string s, partition it into one or more substrings such that the
characters in each substring are unique (no repeated character within a piece).
Return the minimum number of substrings in such a partition.

Constraints:
  1 <= s.length <= 10^5
  s consists of only lowercase English letters.

Example:
  Input:  s = "abacaba"
  Output: 4
  (One optimal partition: "ab", "ac", "ab", "a" -> 4 substrings.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
One could try all possible places to cut the string and recursively/DP over
which partition yields the fewest pieces while keeping every piece's characters
unique. The number of partition points is exponential in the naive recursive
form, and even a DP would be more work than necessary because the structure of
this problem makes a simple greedy provably optimal. So the exhaustive approach
is overkill.

--- OPTIMAL (how I'd explain it in an interview) ---
Greedy: extend the current substring as far as possible. Keep a set (or 26-bit
mask) of characters seen in the current piece. When the next character is
already present, we are forced to start a new substring (increment the count and
reset the set, then add the current char). This greedy is optimal because we
never gain by cutting earlier than necessary. Using a bitmask of 26 letters
makes membership and reset O(1). One pass, O(n) time, O(1) space.
*/

class OptimalPartitionOfString {

    public int partitionString(String s) {
        int count = 1;   // we always have at least one substring
        int mask = 0;    // bitmask of letters in the current substring (bit per letter)

        for (int i = 0; i < s.length(); i++) {
            int bit = 1 << (s.charAt(i) - 'a');
            if ((mask & bit) != 0) {     // char already in current piece -> conflict
                count++;                 // start a new substring
                mask = 0;                // reset the seen-set for the new piece
            }
            mask |= bit;                 // mark this char as present
        }
        return count;
    }

    public static void main(String[] args) {
        OptimalPartitionOfString sol = new OptimalPartitionOfString();
        System.out.println(sol.partitionString("abacaba")); // 4
        System.out.println(sol.partitionString("ssssss"));   // 6
    }
}

/* COMPLEXITY: Time O(n), Space O(1).
   TIPS/GOTCHAS: Greedy "extend until a repeat" is provably optimal here; a 26-bit mask gives O(1) membership check and instant reset. */
