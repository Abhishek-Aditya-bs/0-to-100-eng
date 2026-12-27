/*
Problem 26: Lexicographical Numbers  [Math & Geometry | Medium]
LeetCode: 386 - https://leetcode.com/problems/lexicographical-numbers/

--- PROBLEM STATEMENT ---
Given an integer n, return all integers in the range [1, n] sorted in
lexicographical (dictionary) order. You must solve it in O(n) time and O(1) extra
space (besides the output).

Constraints: 1 <= n <= 5 * 1e4.

Example:
  Input: n = 13
  Output: [1,10,11,12,13,2,3,4,5,6,7,8,9]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach is to create the list [1..n], convert each number to a string,
and sort with a lexicographic string comparator, then map back to integers. That
is O(n log n) time plus O(n) string-conversion overhead and O(n) extra space for
strings. It works but violates the required O(n)/O(1) constraint.

--- OPTIMAL (how I'd explain it in an interview) ---
Think of the numbers as a 10-ary trie (root has children 1..9, each node has
children appending 0..9). A pre-order DFS of this trie visits numbers in exactly
lexicographic order. We simulate it iteratively starting at 1: to go deeper try
curr*10 (if <= n); otherwise move to a sibling curr+1, but if curr ends in 9 or
curr+1 overflows past n, climb up by dividing by 10 until curr+1 is valid. This
generates all n numbers in O(n) with O(1) extra space.
*/

import java.util.ArrayList;
import java.util.List;

class LexicographicalNumbers {

    public List<Integer> lexicalOrder(int n) {
        List<Integer> result = new ArrayList<>(n);
        int curr = 1; // pre-order traversal of the 10-ary trie starts at "1"
        for (int i = 0; i < n; i++) {
            result.add(curr);
            if (curr * 10 <= n) {
                // Go one level deeper (append a 0): 1 -> 10.
                curr *= 10;
            } else {
                // Can't go deeper; try the next sibling, climbing up while needed.
                while (curr % 10 == 9 || curr + 1 > n) {
                    curr /= 10; // backtrack to parent
                }
                curr += 1; // move to next sibling
            }
        }
        return result;
    }

    public static void main(String[] args) {
        LexicographicalNumbers sol = new LexicographicalNumbers();
        System.out.println(sol.lexicalOrder(13)); // [1,10,11,12,13,2,3,4,5,6,7,8,9]
        System.out.println(sol.lexicalOrder(2));  // [1,2]
    }
}

/* COMPLEXITY: Time O(n), Space O(1) extra (output excluded).
   TIPS/GOTCHAS: The "climb up while curr%10==9 or curr+1>n" loop is the tricky part — it pops finished trie branches. */
