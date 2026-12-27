/*
Problem 21: Most Beautiful Item for Each Query  [Binary Search | Medium]
LeetCode: 2070 - https://leetcode.com/problems/most-beautiful-item-for-each-query/

--- PROBLEM STATEMENT ---
You are given a 2D array items where items[i] = [price_i, beauty_i] describes an item,
and an array queries. For each queries[j] you must find the maximum beauty among all
items whose price is <= queries[j]. If no item has price <= queries[j], the answer is 0.
Return an array answer where answer[j] is the answer to the j-th query.

Constraints:
  1 <= items.length, queries.length <= 1e5
  items[i].length == 2
  1 <= price_i, beauty_i, queries[j] <= 1e9

Example:
  Input: items = [[1,2],[3,2],[2,4],[5,6],[3,5]], queries = [1,2,3,4,5,6]
  Output: [2,4,5,5,6,6]
  (e.g. for query 3 the items with price<=3 are beauties {2,2,4,5} -> max 5)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each query, scan every item and track the max beauty among items whose price is
<= the query value. That is O(Q * N) which with N,Q up to 1e5 is ~1e10 operations,
far too slow. It does no preprocessing and re-derives everything per query, so it
wastes the structure of the problem.

--- OPTIMAL (how I'd explain it in an interview) ---
Sort items by price. Build a prefix-max array of beauty so that prefixMax[i] = the best
beauty among all items with index <= i (i.e. with price <= items[i].price). Now beauty
is monotonically non-decreasing as price grows. For each query, binary-search for the
rightmost item whose price <= query (upper bound minus one), and the precomputed
prefix-max at that index is the answer; if no such item, answer is 0. Sorting is
O(N log N) and each query is O(log N).
*/

import java.util.Arrays;

class MostBeautifulItemForEachQuery {

    int[] maximumBeauty(int[][] items, int[] queries) {
        // Sort items by ascending price so prices form a searchable sorted axis.
        Arrays.sort(items, (a, b) -> Integer.compare(a[0], b[0]));

        int n = items.length;
        // prefixMaxBeauty[i] = best beauty among items[0..i] (all with price <= items[i].price).
        int[] prefixMaxBeauty = new int[n];
        prefixMaxBeauty[0] = items[0][1];
        for (int i = 1; i < n; i++) {
            prefixMaxBeauty[i] = Math.max(prefixMaxBeauty[i - 1], items[i][1]);
        }

        int[] ans = new int[queries.length];
        for (int q = 0; q < queries.length; q++) {
            // Find rightmost index whose price <= queries[q] via binary search (upper bound - 1).
            int lo = 0, hi = n - 1, idx = -1;
            while (lo <= hi) {
                int mid = lo + (hi - lo) / 2;
                if (items[mid][0] <= queries[q]) {
                    idx = mid;      // mid is a valid candidate; try to go further right
                    lo = mid + 1;
                } else {
                    hi = mid - 1;   // price too big; search left half
                }
            }
            // If idx == -1 no item is affordable -> 0; else use the prefix max at idx.
            ans[q] = (idx == -1) ? 0 : prefixMaxBeauty[idx];
        }
        return ans;
    }

    public static void main(String[] args) {
        MostBeautifulItemForEachQuery s = new MostBeautifulItemForEachQuery();
        int[][] items = {{1, 2}, {3, 2}, {2, 4}, {5, 6}, {3, 5}};
        int[] queries = {1, 2, 3, 4, 5, 6};
        System.out.println(Arrays.toString(s.maximumBeauty(items, queries))); // [2, 4, 5, 5, 6, 6]

        int[][] items2 = {{1, 2}, {1, 2}, {1, 3}, {1, 4}};
        int[] queries2 = {1};
        System.out.println(Arrays.toString(s.maximumBeauty(items2, queries2))); // [4]
    }
}

/* COMPLEXITY: Time O((N + Q) log N), Space O(N) for the prefix-max array.
   TIPS/GOTCHAS: Build prefix-max AFTER sorting; answer is 0 (not -1) when no item is affordable. */
