/*
Problem 54: Nested List Weight Sum  [Graphs | Medium]
LeetCode: 339 - https://leetcode.com/problems/nested-list-weight-sum/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
You are given a nested list of integers nestedList. Each element is either an integer or a
list whose elements may themselves be integers or further lists. The DEPTH of an integer is
the number of lists it is inside: top-level integers have depth 1, integers inside one list
have depth 2, and so on. Return the sum of every integer multiplied by its depth.

You are GIVEN the NestedInteger interface (you do not implement it):
  boolean isInteger();              // true if it holds a single integer
  Integer getInteger();             // the integer, or null if it's a list
  List<NestedInteger> getList();    // the nested list, or null if it's an integer

Constraints:
  1 <= nestedList.length <= 50
  Integer values in range [-100, 100]; nesting depth <= 50.

Example:
  Input: [[1,1],2,[1,1]]
  Output: 10   (four 1's at depth 2 -> 4*1*2 = 8, plus one 2 at depth 1 -> 2; total 10)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
One naive idea is to repeatedly scan the structure once per depth level, summing only the
integers found exactly at the current depth and looping until no deeper integers remain.
That re-traverses shallow elements many times, giving O(n * maxDepth) work. It's also
clumsy to implement because you must track which depth you're currently extracting.

--- OPTIMAL (how I'd explain it in an interview) ---
This is a tree/graph traversal: treat each NestedInteger as a node and recurse. Do a single
DFS carrying the current depth; at each integer add value*depth, and at each list recurse on
its children with depth+1. Each node is visited exactly once, giving O(n) time and O(maxDepth)
recursion-stack space. (An iterative BFS with a queue of (node, depth) pairs is an equivalent
single-pass alternative.)
*/

import java.util.List;
import java.util.ArrayList;

class NestedListWeightSum {

    // ---- Given interface (provided by LeetCode); implemented here so the file compiles ----
    interface NestedInteger {
        boolean isInteger();
        Integer getInteger();
        List<NestedInteger> getList();
    }

    public int depthSum(List<NestedInteger> nestedList) {
        return dfs(nestedList, 1); // top level starts at depth 1
    }

    private int dfs(List<NestedInteger> list, int depth) {
        int sum = 0;
        for (NestedInteger ni : list) {
            if (ni.isInteger()) {
                sum += ni.getInteger() * depth;        // integer contributes value * its depth
            } else {
                sum += dfs(ni.getList(), depth + 1);   // recurse one level deeper
            }
        }
        return sum;
    }

    // ---- Minimal concrete implementation of NestedInteger for the demo ----
    static class NI implements NestedInteger {
        private Integer value;                       // non-null => holds an integer
        private List<NestedInteger> list;            // non-null => holds a list

        NI(int v) { this.value = v; }
        NI(List<NestedInteger> l) { this.list = l; }

        public boolean isInteger() { return value != null; }
        public Integer getInteger() { return value; }
        public List<NestedInteger> getList() { return list; }
    }

    public static void main(String[] args) {
        NestedListWeightSum sol = new NestedListWeightSum();

        // Build [[1,1],2,[1,1]]
        List<NestedInteger> inner1 = new ArrayList<>(List.of(new NI(1), new NI(1)));
        List<NestedInteger> inner2 = new ArrayList<>(List.of(new NI(1), new NI(1)));
        List<NestedInteger> top = new ArrayList<>(List.of(new NI(inner1), new NI(2), new NI(inner2)));
        System.out.println(sol.depthSum(top)); // 10

        // Build [1,[4,[6]]] -> 1*1 + 4*2 + 6*3 = 27
        List<NestedInteger> deep = new ArrayList<>(List.of(new NI(6)));
        List<NestedInteger> mid = new ArrayList<>(List.of(new NI(4), new NI(deep)));
        List<NestedInteger> top2 = new ArrayList<>(List.of(new NI(1), new NI(mid)));
        System.out.println(sol.depthSum(top2)); // 27
    }
}

/* COMPLEXITY: Time O(n) where n is total number of nested elements (each visited once),
   Space O(maxDepth) for the recursion stack.
   TIPS/GOTCHAS: Top-level depth is 1, not 0. Follow-up #364 (Weight Sum II) flips the weights
   (deeper = lighter) - there you'd compute (maxDepth - depth + 1) or use a two-pass/level-sum trick. */
