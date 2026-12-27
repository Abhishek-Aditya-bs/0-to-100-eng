/*
Problem 08: Spiral Matrix IV  [Math & Geometry | Medium]
LeetCode: 2326 - https://leetcode.com/problems/spiral-matrix-iv/

--- PROBLEM STATEMENT ---
You are given two integers m and n and the head of a singly linked list. Fill an m x n matrix
with the list's values in spiral order (top row L->R, right col T->B, bottom row R->L, left col
B->T, spiraling inward). After all list values are placed, fill any remaining cells with -1.
Constraints: 1 <= m, n <= 1e5; 1 <= m*n <= 1e5; list length in [1, m*n]; 0 <= Node.val <= 1000.
Example:
  Input:  m = 3, n = 5, head = [3,0,2,6,8,1,7,9,4,2,5,5,0]
  Output: [[3,0,2,6,8],
           [5,0,-1,-1,1],
           [5,2,4,9,7]]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive approach copies the linked list into an array first (so we can index it), then writes
that array into the matrix in spiral order using a visited grid and direction turning. Copying
to an array is O(L) extra space, and a visited[][] grid adds O(m*n) more, even though the spiral
pattern itself is fully determined by boundaries and needs no visited tracking.

--- OPTIMAL (how I'd explain it in an interview) ---
Pre-fill the matrix with -1, then traverse it in spiral order using the four-boundary technique
(top, bottom, left, right). Advance the linked-list pointer as you visit each cell, writing the
node's value and moving to node.next; once the list is exhausted, stop (the rest stays -1). This
streams the list directly into the spiral, needing no extra array and no visited grid. Time
O(m*n), space O(1) beyond the output.
*/

import java.util.Arrays;

class SpiralMatrixIV {

    static class ListNode {
        int val;
        ListNode next;
        ListNode(int val) { this.val = val; }
    }

    public int[][] spiralMatrix(int m, int n, ListNode head) {
        int[][] grid = new int[m][n];
        for (int[] row : grid) Arrays.fill(row, -1);   // default fill for leftover cells

        int top = 0, bottom = m - 1, left = 0, right = n - 1;

        // Walk the spiral; stop the moment the list runs out.
        while (head != null && top <= bottom && left <= right) {
            for (int c = left; c <= right && head != null; c++) {   // top row L->R
                grid[top][c] = head.val; head = head.next;
            }
            top++;
            for (int r = top; r <= bottom && head != null; r++) {   // right col T->B
                grid[r][right] = head.val; head = head.next;
            }
            right--;
            if (top <= bottom) {
                for (int c = right; c >= left && head != null; c--) { // bottom row R->L
                    grid[bottom][c] = head.val; head = head.next;
                }
                bottom--;
            }
            if (left <= right) {
                for (int r = bottom; r >= top && head != null; r--) { // left col B->T
                    grid[r][left] = head.val; head = head.next;
                }
                left++;
            }
        }
        return grid;
    }

    private static ListNode build(int[] vals) {
        ListNode dummy = new ListNode(0), tail = dummy;
        for (int v : vals) { tail.next = new ListNode(v); tail = tail.next; }
        return dummy.next;
    }

    public static void main(String[] args) {
        SpiralMatrixIV sol = new SpiralMatrixIV();

        ListNode head = build(new int[]{3, 0, 2, 6, 8, 1, 7, 9, 4, 2, 5, 5, 0});
        System.out.println(Arrays.deepToString(sol.spiralMatrix(3, 5, head)));
        // [[3, 0, 2, 6, 8], [5, 0, -1, -1, 1], [5, 2, 4, 9, 7]]

        ListNode head2 = build(new int[]{0, 1, 2});
        System.out.println(Arrays.deepToString(sol.spiralMatrix(1, 4, head2)));
        // [[0, 1, 2, -1]]
    }
}

/* COMPLEXITY: Time O(m*n), Space O(1) extra (output excluded).
   TIPS/GOTCHAS: Pre-fill with -1 so unused cells are correct automatically. Add `&& head != null`
   inside every inner loop AND the outer while so you stop the instant the list ends. */
