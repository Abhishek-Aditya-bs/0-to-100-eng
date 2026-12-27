/*
Problem 34: Minimum Deletions to Make Character Frequencies Unique  [Greedy | Medium]
LeetCode: 1647 - https://leetcode.com/problems/minimum-deletions-to-make-character-frequencies-unique/

--- PROBLEM STATEMENT ---
A string s is called "good" if there are no two different characters in s that have the same
frequency. Given a string s, return the minimum number of characters you need to delete to
make s good.

The frequency of a character is the number of times it appears in the string.

Constraints:
- 1 <= s.length <= 10^5
- s contains only lowercase English letters.

Example:
Input: s = "aaabbbcc"
Output: 2
Explanation: Frequencies are a=3, b=3, c=2. Delete two characters (e.g. one 'b' and one 'c')
to get a=3, b=2, c=1 (all unique). Answer is 2.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Count each character's frequency. To resolve collisions you could try all combinations of how
much to reduce each colliding frequency and pick the minimum total deletions. That blows up
combinatorially because each of up to 26 frequencies can be reduced to many values. We need a
greedy ordering instead of search.

--- OPTIMAL (how I'd explain it in an interview) ---
Count frequencies of the 26 letters. Track a set of frequencies already "used". Process each
frequency: while it is greater than 0 and already used, decrement it (one deletion each step)
until it becomes unused or hits 0. Add deletions accordingly and mark the final value used.
Greedily lowering each duplicate to the next free slot is optimal because every collision must
be broken and lowering by the minimum needed never hurts. O(n + 26 * 26) time.
*/

import java.util.HashSet;
import java.util.Set;

class MinimumDeletionsToMakeCharacterFrequenciesUnique {

    public int minDeletions(String s) {
        int[] freq = new int[26];
        for (char c : s.toCharArray()) freq[c - 'a']++;

        Set<Integer> used = new HashSet<>(); // frequencies already taken
        int deletions = 0;

        for (int f : freq) {
            // Lower f until it is either 0 or a frequency no one else uses.
            while (f > 0 && used.contains(f)) {
                f--;          // delete one occurrence
                deletions++;
            }
            if (f > 0) used.add(f); // claim this frequency (f == 0 means letter gone)
        }
        return deletions;
    }

    public static void main(String[] args) {
        MinimumDeletionsToMakeCharacterFrequenciesUnique sol =
                new MinimumDeletionsToMakeCharacterFrequenciesUnique();
        System.out.println(sol.minDeletions("aaabbbcc")); // 2
        System.out.println(sol.minDeletions("ceabaacb")); // 2
    }
}

/* COMPLEXITY: Time O(n) to count + O(26^2) worst case to resolve, Space O(26).
   TIPS/GOTCHAS: Frequencies that reach 0 should NOT be added to the used set (multiple letters
   can have zero count). Use a HashSet for O(1) "is this frequency taken?" checks. */
