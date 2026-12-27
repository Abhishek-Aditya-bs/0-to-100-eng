/*
Problem 15: Backspace String Compare  [Two Pointers | Easy]
LeetCode: 844 - https://leetcode.com/problems/backspace-string-compare/

--- PROBLEM STATEMENT ---
Given two strings s and t, return true if they are equal when both are typed into empty
text editors. '#' means a backspace character. Note that after backspacing an empty
text, the text will continue empty.

Constraints:
  1 <= s.length, t.length <= 200
  s and t only contain lowercase letters and '#' characters.

Example:
  Input:  s = "ab#c", t = "ad#c"
  Output: true
  (Both become "ac": "ab#c" -> "ac", "ad#c" -> "ac".)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Build the final text for each string with a stack (or StringBuilder): push letters and
pop on '#', then compare the two resulting strings for equality. This is O(n + m) time
and very intuitive, but it uses O(n + m) extra space to materialize both processed
strings. The follow-up explicitly asks for O(1) space, which the stack approach fails.

--- OPTIMAL (how I'd explain it in an interview) ---
Two pointers scanning each string from the RIGHT, since a backspace only affects
characters to its left. Walk a pointer backward; whenever you hit '#', increment a skip
counter; whenever you hit a letter while skip > 0, consume the skip (this char was
deleted). The first letter that survives skipping is the next "real" character. Compare
the surviving characters of s and t one at a time; if they ever differ, or one runs out
before the other, return false. This is O(n + m) time and O(1) extra space.
*/

class BackspaceStringCompare {

    public boolean backspaceCompare(String s, String t) {
        int i = s.length() - 1; // pointer into s, from the right
        int j = t.length() - 1; // pointer into t, from the right

        while (i >= 0 || j >= 0) {
            i = nextValidIndex(s, i); // next surviving char index in s
            j = nextValidIndex(t, j); // next surviving char index in t

            if (i >= 0 && j >= 0) {
                if (s.charAt(i) != t.charAt(j)) {
                    return false; // surviving chars differ
                }
            } else if (i >= 0 || j >= 0) {
                return false; // one string still has a char, the other is exhausted
            }
            i--;
            j--;
        }
        return true;
    }

    // Move backward from index, skipping deleted chars; return index of next real char (or -1)
    private int nextValidIndex(String str, int index) {
        int skip = 0; // number of pending backspaces
        while (index >= 0) {
            if (str.charAt(index) == '#') {
                skip++;        // a backspace: delete one upcoming letter
                index--;
            } else if (skip > 0) {
                skip--;        // this letter is consumed by a pending backspace
                index--;
            } else {
                break;         // surviving real character
            }
        }
        return index;
    }

    public static void main(String[] args) {
        BackspaceStringCompare sol = new BackspaceStringCompare();
        System.out.println(sol.backspaceCompare("ab#c", "ad#c")); // true
        System.out.println(sol.backspaceCompare("a#c", "b"));     // false
    }
}

/* COMPLEXITY: Time O(n + m), Space O(1) (no rebuilt strings). TIPS/GOTCHAS: Scan from
   the RIGHT and track a skip counter; '#' on empty text is a no-op, and you must handle
   the case where one string still has surviving chars after the other is exhausted. */
