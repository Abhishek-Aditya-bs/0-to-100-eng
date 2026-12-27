/*
Problem 12: Find First Palindromic String in the Array  [Two Pointers | Easy]
LeetCode: 2108 - https://leetcode.com/problems/find-first-palindromic-string-in-the-array/

--- PROBLEM STATEMENT ---
Given an array of strings words, return the first palindromic string in the array.
If there is no such string, return an empty string "". A string is palindromic if it
reads the same forward and backward.

Constraints:
  1 <= words.length <= 100
  1 <= words[i].length <= 100
  words[i] consists only of lowercase English letters.

Example:
  Input:  words = ["abc","car","ada","racecar","cool"]
  Output: "ada"
  ("ada" is the first string in the array that is a palindrome.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each word, build its reverse (e.g. via StringBuilder.reverse) and compare the
reversed string to the original; return the first word that equals its reverse. This
is simple and correct but allocates a new reversed string for every word, costing
extra O(L) space per check. Time is O(n * L) overall where L is word length, but the
allocations are avoidable.

--- OPTIMAL (how I'd explain it in an interview) ---
Same scan order, but test each word in place with two pointers: one at the start and
one at the end, moving inward and comparing characters. The moment a mismatch is found
the word isn't a palindrome and we move on; if the pointers cross with no mismatch it
is a palindrome and we return it immediately. This uses O(1) extra space per check and
short-circuits early, returning the first palindrome encountered.
*/

class FindFirstPalindromicStringInTheArray {

    public String firstPalindrome(String[] words) {
        // Scan words in order; return the first that is a palindrome
        for (String w : words) {
            if (isPalindrome(w)) {
                return w;
            }
        }
        return ""; // none found
    }

    // Two-pointer palindrome check, O(1) extra space
    private boolean isPalindrome(String s) {
        int left = 0, right = s.length() - 1;
        while (left < right) {
            if (s.charAt(left) != s.charAt(right)) {
                return false; // mismatch -> not a palindrome
            }
            left++;
            right--;
        }
        return true;
    }

    public static void main(String[] args) {
        FindFirstPalindromicStringInTheArray sol = new FindFirstPalindromicStringInTheArray();
        System.out.println(sol.firstPalindrome(new String[]{"abc", "car", "ada", "racecar", "cool"})); // ada
        System.out.println("\"" + sol.firstPalindrome(new String[]{"def", "ghi"}) + "\""); // ""
    }
}

/* COMPLEXITY: Time O(n * L) worst case (n words, L max length), Space O(1) extra.
   TIPS/GOTCHAS: Return "" (not null) when no palindrome exists; the two-pointer check
   avoids allocating a reversed copy of every word. */
