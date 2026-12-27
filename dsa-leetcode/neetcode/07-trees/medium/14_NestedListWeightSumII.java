/*
Problem 14: Nested List Weight Sum II  [Trees | Medium]
LeetCode: 364 - https://leetcode.com/problems/nested-list-weight-sum-ii/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
You are given a nested list of integers nestedList. Each element is either an integer or a list
whose elements may also be integers or other lists.
The depth of an integer is the number of lists it is inside of. Let maxDepth be the maximum depth
of any integer. The WEIGHT of an integer is maxDepth - (its depth) + 1 (i.e. weights are assigned
bottom-up: the deepest integers get weight 1, the shallowest get the largest weight).
Return the sum of each integer multiplied by its weight.

Constraints:
  - 1 <= nestedList.length <= 50
  - Integer values are in [-100, 100]; nesting depth <= 50.

Example:
  Input:  [[1,1], 2, [1,1]]
  Output: 8
  Explanation: maxDepth = 2. The four 1's are at depth 2 -> weight 1; the 2 is at depth 1 -> weight 2.
               4*(1*1) + 1*(2*2) = 4 + 4 = 8.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Two passes: first DFS to find maxDepth, then a second DFS that, for each integer at depth d, adds
val * (maxDepth - d + 1). This is correct and O(n) time but conceptually requires knowing maxDepth
up front, doing two traversals, and O(maxDepth) stack space.

--- OPTIMAL (how I'd explain it in an interview) ---
Single-pass BFS with an accumulator trick. Maintain a running 'levelSum' added across levels and a
'total'. At each BFS level, add that level's integers into levelSum, then add levelSum into total.
Integers from shallower levels are re-added on every subsequent level, so a value at depth d ends up
counted (maxDepth - d + 1) times — exactly its weight — without ever computing maxDepth explicitly.
O(n) time, O(width) queue space.
*/

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;

class NestedListWeightSumII {

    // Minimal stand-in for LeetCode's NestedInteger interface.
    interface NestedInteger {
        boolean isInteger();
        Integer getInteger();
        List<NestedInteger> getList();
    }

    // Concrete implementation so main() can build examples.
    static class NI implements NestedInteger {
        private Integer value;
        private List<NestedInteger> list;
        NI(int v) { this.value = v; }
        NI(List<NestedInteger> l) { this.list = l; }
        public boolean isInteger() { return value != null; }
        public Integer getInteger() { return value; }
        public List<NestedInteger> getList() { return list; }
    }

    public int depthSumInverse(List<NestedInteger> nestedList) {
        int total = 0;       // final answer
        int levelSum = 0;    // cumulative sum of all integers seen at/above the current level
        Queue<NestedInteger> queue = new ArrayDeque<>(nestedList);

        while (!queue.isEmpty()) {
            int size = queue.size();
            for (int i = 0; i < size; i++) {       // process exactly one BFS level
                NestedInteger ni = queue.poll();
                if (ni.isInteger()) {
                    levelSum += ni.getInteger();   // add this integer once for THIS level...
                } else {
                    queue.addAll(ni.getList());     // enqueue children for the next level
                }
            }
            // ...then re-add the whole accumulated levelSum to total. Shallower integers,
            // being already in levelSum, get added again on every deeper level -> higher weight.
            total += levelSum;
        }
        return total;
    }

    public static void main(String[] args) {
        NestedListWeightSumII sol = new NestedListWeightSumII();

        // Example: [[1,1], 2, [1,1]] -> 8
        List<NestedInteger> a = new ArrayList<>(List.of(new NI(1), new NI(1)));
        List<NestedInteger> b = new ArrayList<>(List.of(new NI(1), new NI(1)));
        List<NestedInteger> root = new ArrayList<>(List.of(new NI(a), new NI(2), new NI(b)));
        System.out.println("Sum: " + sol.depthSumInverse(root)); // 8

        // Example: [1, [4, [6]]] -> 1*3 + 4*2 + 6*1 = 17
        List<NestedInteger> inner = new ArrayList<>(List.of(new NI(6)));
        List<NestedInteger> mid = new ArrayList<>(List.of(new NI(4), new NI(inner)));
        List<NestedInteger> root2 = new ArrayList<>(List.of(new NI(1), new NI(mid)));
        System.out.println("Sum: " + sol.depthSumInverse(root2)); // 17
    }
}

/* COMPLEXITY: Time O(n) over all integers/lists, Space O(width) for the BFS queue.
   TIPS/GOTCHAS: This is the INVERSE of Nested List Weight Sum I (shallow = heavy here). The
   re-adding-levelSum trick avoids a separate maxDepth pass; the same logic also works via DFS
   if you track each level's sum. */
