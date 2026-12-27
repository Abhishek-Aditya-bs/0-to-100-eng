/*
Problem 02: Baseball Game  [Stack | Easy]
LeetCode: 682 - https://leetcode.com/problems/baseball-game/

--- PROBLEM STATEMENT ---
You record a baseball game's points as a list of string operations. For each operation:
  integer x -> record a new score of x.
  "+"       -> record a new score that is the SUM of the previous TWO scores.
  "D"       -> record a new score that is DOUBLE the previous score.
  "C"       -> invalidate (remove) the previous score.
Return the sum of all scores remaining in the record after applying every operation.

Constraints:
  1 <= operations.length <= 1000
  Operations are valid: there is always a previous score for "+", "D", "C" and at least
  two previous scores for "+". Scores fit in a 32-bit integer.

Example:
  Input:  ops = ["5","2","C","D","+"]
  Output: 30
  Explanation: 5 -> [5]; 2 -> [5,2]; C removes 2 -> [5]; D -> [5,10]; + -> [5,10,15]. Sum = 30.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Use a plain dynamic array (list) as the record. Append values for integers, look back at
the last one or two entries for "D" and "+", and remove the last entry for "C". At the
end sum everything. This is already efficient; the only "naive" variant would be repeatedly
re-scanning the list to find the last valid entries, which is unnecessary. Time O(n), space O(n).

--- OPTIMAL (how I'd explain it in an interview) ---
The record is inherently LIFO: every operation only ever touches the most recent score(s),
so a stack is the natural fit. Push parsed integers; for "C" pop once; for "D" push
2*peek; for "+" push the sum of the top two values (peek both). After processing, sum the
stack. Each operation is O(1), giving O(n) time and O(n) space.
*/

import java.util.Deque;
import java.util.ArrayDeque;

class BaseballGame {

    public int calPoints(String[] operations) {
        Deque<Integer> stack = new ArrayDeque<>();   // holds the valid recorded scores
        for (String op : operations) {
            switch (op) {
                case "C":
                    stack.pop();                     // cancel the previous score
                    break;
                case "D":
                    stack.push(2 * stack.peek());    // double the previous score
                    break;
                case "+": {
                    int top = stack.pop();           // temporarily remove top
                    int sum = top + stack.peek();    // sum of the two most recent
                    stack.push(top);                 // restore the one we popped
                    stack.push(sum);                 // record the new combined score
                    break;
                }
                default:
                    stack.push(Integer.parseInt(op)); // a plain integer score
            }
        }
        int total = 0;
        for (int v : stack) total += v;              // sum of all remaining scores
        return total;
    }

    public static void main(String[] args) {
        BaseballGame s = new BaseballGame();
        System.out.println(s.calPoints(new String[]{"5","2","C","D","+"}));        // 30
        System.out.println(s.calPoints(new String[]{"5","-2","4","C","D","9","+","+"})); // 27
        System.out.println(s.calPoints(new String[]{"1","C"}));                    // 0
    }
}

/* COMPLEXITY: Time O(n), Space O(n).
   TIPS/GOTCHAS: For "+" you peek the top TWO without losing them — pop/peek/restore, or index a list. Watch negative integers. */
