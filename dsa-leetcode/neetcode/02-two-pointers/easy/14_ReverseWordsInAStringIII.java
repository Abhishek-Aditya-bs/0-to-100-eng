/*
Problem 14: Reverse Words in a String III  [Two Pointers | Easy]
LeetCode: 557 - https://leetcode.com/problems/reverse-words-in-a-string-iii/

--- PROBLEM STATEMENT ---
Given a string s, reverse the order of characters in each word within a sentence while
still preserving whitespace and initial word order.

Constraints:
  1 <= s.length <= 5 * 10^4
  s contains printable ASCII characters.
  s does not contain leading or trailing spaces.
  There is at least one word in s, and all words are separated by a single space.

Example:
  Input:  s = "Let's take LeetCode contest"
  Output: "s'teL ekat edoCteeL tsetnoc"
  (Each word is reversed in place; word order and the single spaces are preserved.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Split the string on spaces into an array of words, reverse each word (e.g. with
StringBuilder.reverse), then join the reversed words back together with single spaces.
This is correct and very readable, runs in O(n) time, but it allocates the split array,
a StringBuilder per word, and the joined result, so it uses O(n) extra space and does
multiple passes/allocations.

--- OPTIMAL (how I'd explain it in an interview) ---
Convert the string to a char array and process it in one pass with two pointers. Scan
to find each word's boundaries (start index and the space/end after it), then reverse
just that segment in place by swapping the inner two pointers toward the middle. Move
past the space and repeat for the next word. This preserves word order and the single
spaces automatically and uses only the char-array buffer (unavoidable since Java
Strings are immutable) with O(1) extra working space.
*/

class ReverseWordsInAStringIII {

    public String reverseWords(String s) {
        char[] arr = s.toCharArray();
        int n = arr.length;
        int i = 0;
        while (i < n) {
            int start = i;
            // advance to the end of the current word (stop at space or array end)
            while (i < n && arr[i] != ' ') {
                i++;
            }
            // reverse the word [start, i-1] in place
            reverse(arr, start, i - 1);
            // skip the single space (i points at it or at n)
            i++;
        }
        return new String(arr);
    }

    // in-place two-pointer reversal of arr[l..r]
    private void reverse(char[] arr, int l, int r) {
        while (l < r) {
            char tmp = arr[l];
            arr[l] = arr[r];
            arr[r] = tmp;
            l++;
            r--;
        }
    }

    public static void main(String[] args) {
        ReverseWordsInAStringIII sol = new ReverseWordsInAStringIII();
        System.out.println(sol.reverseWords("Let's take LeetCode contest")); // s'teL ekat edoCteeL tsetnoc
        System.out.println(sol.reverseWords("Mr Ding")); // rM gniD
    }
}

/* COMPLEXITY: Time O(n) single pass, Space O(n) for the char array (Strings are
   immutable in Java). TIPS/GOTCHAS: Reverse each word in place between its boundaries;
   word order and single spaces stay intact because we only flip within each word. */
