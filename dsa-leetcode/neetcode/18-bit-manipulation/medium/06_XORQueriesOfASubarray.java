/*
Problem 06: XOR Queries of a Subarray  [Bit Manipulation | Medium]
LeetCode: 1310 - https://leetcode.com/problems/xor-queries-of-a-subarray/

--- PROBLEM STATEMENT ---
You are given an array arr of positive integers and a 2D array queries where
queries[i] = [left_i, right_i]. For each query, compute the XOR of elements from index
left_i to right_i inclusive (arr[left] XOR arr[left+1] XOR ... XOR arr[right]).
Return an array answer where answer[i] is the result of the i-th query.

Constraints:
  1 <= arr.length, queries.length <= 3 * 10^4
  1 <= arr[i] <= 10^9
  queries[i].length == 2,  0 <= left_i <= right_i < arr.length

Example:
  Input:  arr = [1,3,4,8], queries = [[0,1],[1,2],[0,3],[3,3]]
  Output: [2,7,14,8]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
For each query, loop from left to right XOR-ing the elements together and store the result.
That is O(q * n) in the worst case (a query may span the whole array), which with both up to
3e4 is up to ~9e8 operations - too slow and wasteful because overlapping ranges recompute the
same XORs repeatedly. We want to answer each query in constant time.

--- OPTIMAL (how I'd explain it in an interview) ---
Use a prefix-XOR array where prefix[i] = arr[0] ^ ... ^ arr[i-1] (prefix[0] = 0). Because XOR
is its own inverse, the XOR over [left, right] equals prefix[right+1] ^ prefix[left]: the shared
prefix [0, left-1] cancels out. Build prefix in O(n), then answer each query in O(1). Total
O(n + q) time, O(n) space (or O(q) extra for the output).
*/

class XORQueriesOfASubarray {
    public int[] xorQueries(int[] arr, int[][] queries) {
        int n = arr.length;
        // prefix[i] = XOR of arr[0..i-1]; prefix[0] = 0 (empty prefix).
        int[] prefix = new int[n + 1];
        for (int i = 0; i < n; i++) prefix[i + 1] = prefix[i] ^ arr[i];

        int[] ans = new int[queries.length];
        for (int i = 0; i < queries.length; i++) {
            int l = queries[i][0], r = queries[i][1];
            // Shared prefix [0, l-1] cancels: XOR(l..r) = prefix[r+1] ^ prefix[l].
            ans[i] = prefix[r + 1] ^ prefix[l];
        }
        return ans;
    }

    public static void main(String[] args) {
        XORQueriesOfASubarray s = new XORQueriesOfASubarray();
        int[] r1 = s.xorQueries(new int[]{1,3,4,8}, new int[][]{{0,1},{1,2},{0,3},{3,3}});
        System.out.println(java.util.Arrays.toString(r1)); // [2, 7, 14, 8]
        int[] r2 = s.xorQueries(new int[]{4,8,2,10}, new int[][]{{2,3},{1,3},{0,0},{0,3}});
        System.out.println(java.util.Arrays.toString(r2)); // [8, 0, 4, 4]
    }
}

/* COMPLEXITY: Time O(n + q), Space O(n) for the prefix array.
   TIPS/GOTCHAS: Use size n+1 with prefix[0]=0 so left=0 needs no special case. XOR being its
   own inverse is what cancels the shared prefix - same trick as prefix sums but with ^. */
