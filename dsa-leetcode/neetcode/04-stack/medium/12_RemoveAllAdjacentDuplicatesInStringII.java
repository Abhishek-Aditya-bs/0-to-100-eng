/*
Problem 12: Remove All Adjacent Duplicates In String II  [Stack | Medium]
LeetCode: 1209 - https://leetcode.com/problems/remove-all-adjacent-duplicates-in-string-ii/

--- PROBLEM STATEMENT ---
You are given a string `s` and an integer `k`. A k-duplicate removal consists of choosing
k adjacent and equal letters from s and removing them, causing the left and right sides of
the deleted substring to concatenate. Repeatedly perform k-duplicate removals on s until no
longer possible. Return the final string. The answer is guaranteed to be unique.

Constraints: 1 <= s.length <= 1e5; 2 <= k <= 1e4; s consists of lowercase English letters.

Example:
  Input:  s = "deeedbbcccbdaa", k = 3
  Output: "aa"
  (deeedbbcccbdaa -> remove "eee" -> ddbbcccbdaa -> remove "ccc" -> ddbbbdaa
   -> remove "bbb" -> dddaa -> remove "ddd" -> aa)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive approach repeatedly scans the string for any run of k equal adjacent letters,
deletes it, and restarts the scan, because deletion can create new adjacencies. Each scan
is O(n) and you may need O(n/k) deletions, with each delete rebuilding the string, giving
roughly O(n^2/k). It's correct but does many full rescans and string copies.

--- OPTIMAL (how I'd explain it in an interview) ---
Use a stack of (character, count) pairs. Scan each char: if it matches the stack top's
character, increment that top's count; otherwise push a new pair with count 1. Whenever a
count reaches k, pop that pair (the k duplicates vanish), which automatically lets the next
char merge with whatever is now on top. After the scan, rebuild the string from the stack
by repeating each character its remaining count times. One O(n) pass.
*/

import java.util.ArrayDeque;
import java.util.Deque;

class RemoveAllAdjacentDuplicatesInStringII {
    public String removeDuplicates(String s, int k) {
        // Each entry: [character, runningCount].
        Deque<int[]> stack = new ArrayDeque<>();
        for (char c : s.toCharArray()) {
            if (!stack.isEmpty() && stack.peek()[0] == c) {
                stack.peek()[1]++;            // extend the current run of same char
                if (stack.peek()[1] == k) {
                    stack.pop();              // a full k-run is removed entirely
                }
            } else {
                stack.push(new int[]{c, 1});  // start a new run
            }
        }
        // Rebuild from the bottom up so order is preserved.
        StringBuilder sb = new StringBuilder();
        var it = stack.descendingIterator();
        while (it.hasNext()) {
            int[] pair = it.next();
            for (int i = 0; i < pair[1]; i++) sb.append((char) pair[0]);
        }
        return sb.toString();
    }

    public static void main(String[] args) {
        RemoveAllAdjacentDuplicatesInStringII sol = new RemoveAllAdjacentDuplicatesInStringII();
        System.out.println(sol.removeDuplicates("deeedbbcccbdaa", 3)); // aa
        System.out.println(sol.removeDuplicates("abcd", 2));           // abcd
        System.out.println(sol.removeDuplicates("pbbcggttciiippooaais", 2)); // ps
    }
}

/* COMPLEXITY: Time O(n) (each char pushed/incremented once), Space O(n) for the stack.
   TIPS/GOTCHAS: Track counts on the stack instead of literal chars so removal is O(1). When a
   count hits k, pop the whole pair so the next char can merge with the new top automatically. */
