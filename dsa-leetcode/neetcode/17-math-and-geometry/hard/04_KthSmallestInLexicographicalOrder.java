/*
Problem 04: K-th Smallest in Lexicographical Order  [Math & Geometry | Hard]
LeetCode: 440 - https://leetcode.com/problems/k-th-smallest-in-lexicographical-order/

--- PROBLEM STATEMENT ---
Given two integers n and k, return the k-th lexicographically smallest integer in the
range [1, n].

Constraints:
  1 <= k <= n <= 10^9

Example:
  Input:  n = 13, k = 2
  Output: 10
  Explanation: Lexicographic order is [1, 10, 11, 12, 13, 2, 3, 4, 5, 6, 7, 8, 9];
               the 2nd element is 10.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Generate all integers 1..n as strings, sort them lexicographically, and return the
k-th. Sorting is O(n log n) time and O(n) space for the list of numbers. With n up to
10^9 that's both too slow and far too memory-hungry, so it only works for small n.

--- OPTIMAL (how I'd explain it in an interview) ---
Picture the numbers as a 10-ary prefix trie rooted at the empty string with children
1..9, each node having children (node*10 + 0..9). A pre-order DFS of this trie visits
numbers in lexicographic order. Instead of walking node by node, I count how many
numbers in [1, n] fall under a given prefix (the size of that subtree) in O(log n).
If the whole subtree under the current prefix has <= remaining steps, I skip it
(advance to the next sibling) and subtract its size; otherwise I descend into it
(multiply prefix by 10). Repeating until k reaches 0 lands on the answer in O((log n)^2).
*/

class KthSmallestInLexicographicalOrder {

    public int findKthNumber(int n, int k) {
        long curr = 1;   // current prefix; we start at the smallest, "1"
        k--;             // we've conceptually consumed "1" as the 1st number
        while (k > 0) {
            long steps = countSteps(n, curr, curr + 1); // numbers with prefix curr
            if (steps <= k) {
                // The entire subtree under curr is too small to contain the target;
                // skip all of it and move to the next sibling prefix (curr + 1).
                k -= steps;
                curr++;
            } else {
                // The target is inside this subtree; descend to the first child (curr*10).
                curr *= 10;
                k--; // descending consumes the node "curr" itself
            }
        }
        return (int) curr;
    }

    // Count integers in [1, n] whose decimal string starts with prefix `curr`,
    // i.e. the count of trie nodes in the level-by-level range [curr, next).
    private long countSteps(long n, long curr, long next) {
        long steps = 0;
        while (curr <= n) {
            // At this depth the prefix range is [curr, next); clamp the upper end to n+1.
            steps += Math.min(n + 1, next) - curr;
            curr *= 10; // go one digit deeper
            next *= 10;
        }
        return steps;
    }

    public static void main(String[] args) {
        KthSmallestInLexicographicalOrder s = new KthSmallestInLexicographicalOrder();
        System.out.println(s.findKthNumber(13, 2));  // 10
        System.out.println(s.findKthNumber(1, 1));   // 1
        System.out.println(s.findKthNumber(100, 10)); // 17
    }
}

/* COMPLEXITY: Time O((log n)^2), Space O(1).
   TIPS/GOTCHAS: Use long for curr/next to avoid overflow when multiplying by 10. Remember
   descending into a child consumes one number (k--), and clamp the subtree count with min(n+1,next). */
