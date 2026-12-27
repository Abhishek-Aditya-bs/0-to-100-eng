/*
Problem 66: First Unique Character in a String  [Arrays & Hashing | Easy]
LeetCode: 387 - https://leetcode.com/problems/first-unique-character-in-a-string/

--- PROBLEM STATEMENT ---
Given a string s, find the first non-repeating character in it and return its index.
If it does not exist, return -1.

Constraints:
  - 1 <= s.length <= 10^5
  - s consists of only lowercase English letters.

Example:
  Input:  s = "loveleetcode"
  Output: 2
  Explanation: 'l' and 'o' repeat; 'v' (index 2) is the first character that appears once.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each character, scan the rest of the string to see whether it appears anywhere
else. The first character whose duplicate is never found is the answer; if none qualify,
return -1. The nested scan makes this O(n^2) time with O(1) space, which is too slow at
n = 10^5.

--- OPTIMAL (how I'd explain it in an interview) ---
Do two linear passes with a frequency table. First pass: count occurrences of each of
the 26 lowercase letters. Second pass: walk the string left to right and return the
index of the first character whose count is exactly 1. Counting then scanning keeps
ordering information (the second pass goes in index order) while making lookups O(1).
Total O(n) time and O(1) space.
*/

class FirstUniqueCharacterInAString {

    public int firstUniqChar(String s) {
        int[] count = new int[26]; // Frequency of each lowercase letter.

        // Pass 1: tally how many times each letter occurs.
        for (int i = 0; i < s.length(); i++) {
            count[s.charAt(i) - 'a']++;
        }

        // Pass 2: in index order, the first letter with frequency 1 is the answer.
        for (int i = 0; i < s.length(); i++) {
            if (count[s.charAt(i) - 'a'] == 1) {
                return i;
            }
        }

        return -1; // No unique character exists.
    }

    public static void main(String[] args) {
        FirstUniqueCharacterInAString sol = new FirstUniqueCharacterInAString();
        System.out.println(sol.firstUniqChar("loveleetcode")); // 2
        System.out.println(sol.firstUniqChar("leetcode"));      // 0
        System.out.println(sol.firstUniqChar("aabb"));          // -1
    }
}

/* COMPLEXITY: Time O(n), Space O(1) (26-entry table).  TIPS/GOTCHAS: Two passes are needed because the
   first unique char must be found in index order; a single map can't cheaply give "first by position". */
