/*
Problem 01: Crawler Log Folder  [Stack | Easy]
LeetCode: 1598 - https://leetcode.com/problems/crawler-log-folder/

--- PROBLEM STATEMENT ---
A file system logs each change-folder operation. Operations are:
  "../" -> move to parent folder (if already in main folder, stay there)
  "./"  -> stay in the same folder
  "x/"  -> move into child folder x (guaranteed to exist)
Given a list of strings logs (the operations performed in order), starting at the
main folder, return the MINIMUM number of operations needed to go back to the main
folder after all operations are applied.

Constraints:
  1 <= logs.length <= 10^3
  Each log is "../", "./", or a valid folder name + "/".

Example:
  Input:  logs = ["d1/","d2/","../","d21/","./"]
  Output: 2
  Explanation: depth after processing = 2, so 2 "../" operations return us to main.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
You could literally build the full path as a list/string, applying each operation by
appending child folders and trimming the last segment on "../". After processing all
logs, count how many segments remain in the path; that count is the answer. This works
but rebuilding/splitting path strings is wasteful. Time O(n) and space O(n) for the path.

--- OPTIMAL (how I'd explain it in an interview) ---
We only ever need the DEPTH from the root, not the actual folder names. Maintain a single
integer depth counter. "x/" increments depth, "../" decrements but never below zero
(clamp at the root), and "./" does nothing. The final depth equals the minimum number of
"../" operations needed to get back to main. This is the stack idea collapsed into a
counter (push -> +1, pop -> -1) giving O(n) time and O(1) space.
*/

import java.util.Deque;
import java.util.ArrayDeque;

class CrawlerLogFolder {

    // O(1)-space counter version (stack collapsed to an int depth).
    public int minOperations(String[] logs) {
        int depth = 0;                       // current distance from the main folder
        for (String op : logs) {
            if (op.equals("../")) {
                if (depth > 0) depth--;      // go up, but never above the root
            } else if (op.equals("./")) {
                // stay in place: no change to depth
            } else {
                depth++;                     // entered a child folder
            }
        }
        return depth;                        // depth == number of "../" needed to return
    }

    // Explicit stack version (same logic) to show the canonical "Stack" approach.
    public int minOperationsStack(String[] logs) {
        Deque<String> stack = new ArrayDeque<>();
        for (String op : logs) {
            if (op.equals("../")) {
                if (!stack.isEmpty()) stack.pop();   // pop one level
            } else if (!op.equals("./")) {
                stack.push(op);                      // push child folder
            }
        }
        return stack.size();
    }

    public static void main(String[] args) {
        CrawlerLogFolder s = new CrawlerLogFolder();
        System.out.println(s.minOperations(new String[]{"d1/","d2/","../","d21/","./"})); // 2
        System.out.println(s.minOperations(new String[]{"d1/","d2/","./","d3/","../","d31/"})); // 3
        System.out.println(s.minOperations(new String[]{"d1/","../","../","../"})); // 0
    }
}

/* COMPLEXITY: Time O(n), Space O(1) for the counter version (O(n) for the stack version).
   TIPS/GOTCHAS: Clamp depth at 0 on "../" — going up from the root is a no-op. "./" changes nothing. */
