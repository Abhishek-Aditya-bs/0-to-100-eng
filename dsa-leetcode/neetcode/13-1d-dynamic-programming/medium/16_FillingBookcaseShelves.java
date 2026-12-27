/*
Problem 16: Filling Bookcase Shelves  [1-D Dynamic Programming | Medium]
LeetCode: 1105 - https://leetcode.com/problems/filling-bookcase-shelves/

--- PROBLEM STATEMENT ---
You are given books[i] = [thickness_i, height_i] and a shelf width shelfWidth.
Place the books in order (left to right). You may put books on a shelf as long as
their total thickness <= shelfWidth, then start a new shelf below. The height of
a shelf equals the max height of the books on it. Books must be placed in the
given order. Return the minimum total height of the bookcase.

Constraints:
  1 <= books.length <= 1000
  1 <= thickness_i <= shelfWidth <= 1000
  1 <= height_i <= 1000

Example:
  Input:  books = [[1,1],[2,3],[2,3],[1,1],[1,1],[1,1],[1,2]], shelfWidth = 4
  Output: 6

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each book decide whether to start a new shelf or continue the current one,
recursing over both choices while respecting the width limit. Because order is
fixed, the only freedom is where each new shelf begins. The branching gives
roughly O(2^n) time. Overlapping subproblems (defined purely by "how many books
already placed") indicate a clean 1-D DP.

--- OPTIMAL (how I'd explain it in an interview) ---
Let dp[i] = min height to place the first i books. For each i, consider the last
shelf containing books j..i-1: extend j leftward from i, accumulating thickness
while it stays <= shelfWidth and tracking the max height on that shelf, then
dp[i] = min over j of dp[j] + maxHeightOfShelf(j..i-1). dp[0] = 0. The answer is
dp[n]. O(n^2) worst case time, O(n) space.
*/

class FillingBookcaseShelves {
    public int minHeightShelves(int[][] books, int shelfWidth) {
        int n = books.length;
        // dp[i] = min total height to arrange the first i books
        int[] dp = new int[n + 1];
        dp[0] = 0;

        for (int i = 1; i <= n; i++) {
            int width = 0;
            int maxH = 0;
            dp[i] = Integer.MAX_VALUE;
            // try making the last shelf hold books j-1 .. i-1 (1-indexed loop on j)
            for (int j = i; j >= 1; j--) {
                width += books[j - 1][0];
                if (width > shelfWidth) break;          // can't fit more on this shelf
                maxH = Math.max(maxH, books[j - 1][1]); // shelf height = max book height
                dp[i] = Math.min(dp[i], dp[j - 1] + maxH);
            }
        }
        return dp[n];
    }

    public static void main(String[] args) {
        FillingBookcaseShelves sol = new FillingBookcaseShelves();
        int[][] books = {{1, 1}, {2, 3}, {2, 3}, {1, 1}, {1, 1}, {1, 1}, {1, 2}};
        System.out.println(sol.minHeightShelves(books, 4)); // 6
        System.out.println(sol.minHeightShelves(new int[][]{{1, 3}, {2, 4}, {3, 2}}, 6)); // 4
    }
}

/* COMPLEXITY: Time O(n^2) worst case, Space O(n).
   TIPS/GOTCHAS: Books must stay in order, so the only decision is where shelves
   break; break the inner loop as soon as accumulated width exceeds shelfWidth. */
