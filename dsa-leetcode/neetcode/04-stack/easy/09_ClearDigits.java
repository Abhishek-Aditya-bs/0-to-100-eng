/*
Problem 09: Clear Digits  [Stack | Easy]
LeetCode: 3174 - https://leetcode.com/problems/clear-digits/

--- PROBLEM STATEMENT ---
You are given a string s consisting of lowercase English letters and digits. Repeatedly
apply the following operation until there are no digits left: delete the FIRST digit (the
left-most digit) and the CLOSEST non-digit character to its LEFT. Return the resulting
string after all digits have been removed. The input is generated such that the operation
can always be applied (every digit has a non-digit character to its left to delete).

Constraints:
  1 <= s.length <= 100
  s consists only of lowercase English letters and digits.

Example:
  Input:  s = "cb34"
  Output: ""
  Explanation: first digit '3' deletes the 'b' to its left -> "c4"; then '4' deletes 'c' -> "".

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Repeatedly scan the string left to right for the first digit, then walk leftward to find the
nearest non-digit character and remove both, rebuilding the string. Each removal restarts the
search. With up to O(n) digits and an O(n) scan/rebuild per removal, this is O(n^2) time and
O(n) space.

--- OPTIMAL (how I'd explain it in an interview) ---
Process the string once with a stack. A non-digit character is pushed. A digit removes the
"closest non-digit to its left", which is precisely the current stack top — so on a digit,
pop one character. Because we always pop the most recent surviving letter, this matches the
deletion rule exactly. The remaining stack, read bottom-to-top, is the answer. O(n) time.
*/

class ClearDigits {

    public String clearDigits(String s) {
        StringBuilder stack = new StringBuilder();   // StringBuilder used as a char stack
        for (char c : s.toCharArray()) {
            if (Character.isDigit(c)) {
                // digit deletes the closest non-digit to its left = current top
                stack.deleteCharAt(stack.length() - 1);
            } else {
                stack.append(c);                     // keep letters
            }
        }
        return stack.toString();
    }

    public static void main(String[] args) {
        ClearDigits s = new ClearDigits();
        System.out.println("[" + s.clearDigits("abc") + "]");  // [abc]
        System.out.println("[" + s.clearDigits("cb34") + "]"); // [] (empty)
        System.out.println("[" + s.clearDigits("a1b2") + "]"); // [] (empty)
    }
}

/* COMPLEXITY: Time O(n), Space O(n).
   TIPS/GOTCHAS: The "closest non-digit to the left" is always the stack top, so a digit is just one pop. Input guarantees the pop is safe. */
