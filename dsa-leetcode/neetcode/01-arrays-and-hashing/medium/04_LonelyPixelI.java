/*
Problem 04: Lonely Pixel I  [Arrays & Hashing | Medium]
LeetCode: 531 - https://leetcode.com/problems/lonely-pixel-i/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Given an m x n picture consisting of black 'B' and white 'W' pixels, return the number of
black lonely pixels. A black lonely pixel is a 'B' that is the ONLY black pixel in its row
AND the only black pixel in its column.

Constraints: m == picture.length; n == picture[i].length; 1 <= m, n <= 500;
picture[i][j] is 'W' or 'B'.

Example:
  Input:  picture = [["W","W","B"],
                     ["W","B","W"],
                     ["B","W","W"]]
  Output: 3
  Explanation: Each 'B' is alone in both its row and its column, so all 3 count.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
A naive approach: for every 'B' cell, scan its entire row and its entire column to count
other black pixels; if both counts are 1 it is lonely. With up to m*n black cells each
scan costs O(m+n), giving O(m*n*(m+n)) which repeats the same row/column counting over and
over.

--- OPTIMAL (how I'd explain it in an interview) ---
The key insight: precompute, in one pass, how many 'B's are in each row and each column
using two count arrays. Then a second pass checks each 'B': it is lonely exactly when its
rowCount and colCount are both 1. This trades the repeated scans for O(m+n) extra space and
makes the whole thing two linear sweeps over the grid, O(m*n) time.
*/

class LonelyPixelI {

    static int findLonelyPixel(char[][] picture) {
        int m = picture.length, n = picture[0].length;
        int[] rowCount = new int[m];   // # of 'B' in each row
        int[] colCount = new int[n];   // # of 'B' in each column

        // Pass 1: tally black pixels per row and per column.
        for (int i = 0; i < m; i++) {
            for (int j = 0; j < n; j++) {
                if (picture[i][j] == 'B') {
                    rowCount[i]++;
                    colCount[j]++;
                }
            }
        }

        // Pass 2: a 'B' is lonely iff it is the only B in both its row and column.
        int lonely = 0;
        for (int i = 0; i < m; i++) {
            for (int j = 0; j < n; j++) {
                if (picture[i][j] == 'B' && rowCount[i] == 1 && colCount[j] == 1) {
                    lonely++;
                }
            }
        }
        return lonely;
    }

    public static void main(String[] args) {
        char[][] p = {
            {'W','W','B'},
            {'W','B','W'},
            {'B','W','W'}
        };
        System.out.println(findLonelyPixel(p)); // 3
    }
}

/* COMPLEXITY: Time O(m*n), Space O(m+n).
   TIPS/GOTCHAS: Two-pass counting beats per-cell rescans; lonely requires BOTH rowCount==1
   AND colCount==1, not just one of them. */
