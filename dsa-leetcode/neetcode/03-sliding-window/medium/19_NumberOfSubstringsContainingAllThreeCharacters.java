/*
Problem 19: Number of Substrings Containing All Three Characters  [Sliding Window | Medium]
LeetCode: 1358 - https://leetcode.com/problems/number-of-substrings-containing-all-three-characters/

--- PROBLEM STATEMENT ---
Given a string s consisting only of characters 'a', 'b' and 'c', return the number of
substrings containing at least one occurrence of all these characters 'a', 'b' and 'c'.

Constraints: 3 <= s.length <= 5e4; s consists only of 'a', 'b', 'c'.

Example:
  Input:  s = "abcabc"
  Output: 10
  Explanation: Substrings containing at least one of each: "abc", "abca", "abcab",
  "abcabc", "bca", "bcab", "bcabc", "cab", "cabc", "abc" (the second one) -> 10 total.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Enumerate all O(n^2) substrings; for each, scan its characters and check whether all of
'a','b','c' appear, counting those that do. Checking each substring is O(n), so the total
is O(n^3) (or O(n^2) with incremental counts). At n = 5e4 even O(n^2) is borderline/too
slow, and O(n^3) is hopeless.

--- OPTIMAL (how I'd explain it in an interview) ---
Use a sliding window with counts of a, b, c. The key observation: fix the right end; once
the window [left..right] contains all three characters, EVERY left-extension further to
the left (indices 0..left) also forms a valid substring ending at right. So once the window
is valid, shrink from the left as far as it stays valid, and then the number of valid
substrings ending at right equals left (the count of choices for the start, i.e. positions
0..left-1). Sum these contributions as right advances. O(n) time, O(1) space.
*/

class NumberOfSubstringsContainingAllThreeCharacters {

    public int numberOfSubstrings(String s) {
        int[] count = new int[3];   // counts of 'a','b','c' in the window
        int left = 0;
        long result = 0;            // use long; counts can be large
        for (int right = 0; right < s.length(); right++) {
            count[s.charAt(right) - 'a']++;          // include current char
            // shrink while the window still has all three, to find smallest valid left
            while (count[0] > 0 && count[1] > 0 && count[2] > 0) {
                count[s.charAt(left) - 'a']--;
                left++;
            }
            // after shrinking, [0..left-1] are all valid start positions for substrings
            // ending at `right`, so add `left` to the answer
            result += left;
        }
        return (int) result;
    }

    public static void main(String[] args) {
        NumberOfSubstringsContainingAllThreeCharacters s =
                new NumberOfSubstringsContainingAllThreeCharacters();
        System.out.println(s.numberOfSubstrings("abcabc")); // 10
        System.out.println(s.numberOfSubstrings("aaacb"));  // 3
        System.out.println(s.numberOfSubstrings("abc"));    // 1
    }
}

/* COMPLEXITY: Time O(n), Space O(1) (3-element count array).
   TIPS/GOTCHAS: The "+= left" trick: after shrinking to the minimal valid window, exactly `left` start positions (0..left-1) yield valid substrings ending here. Result can exceed int range conceptually for huge inputs — accumulate in a long. */
