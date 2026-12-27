/*
Problem 21: Product of Two Run Length Encoded Arrays  [Two Pointers | Medium]
LeetCode: 1868 - https://leetcode.com/problems/product-of-two-run-length-encoded-arrays/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
Run-length encoding (RLE) compresses an integer array nums into a 2D array `encoded`
where each encoded[i] = [val_i, freq_i] means val_i repeated freq_i times.
Example: nums = [1,1,1,2,2,2,2,2] -> encoded = [[1,3],[2,5]].

You are given two RLE arrays encoded1 and encoded2 that decode to full arrays nums1
and nums2 of the SAME length. The product is defined as:
  1. Expand encoded1 -> nums1 and encoded2 -> nums2.
  2. Build prodNums where prodNums[i] = nums1[i] * nums2[i].
  3. Re-compress prodNums into RLE form with MINIMUM possible length.
Return that compressed product. (Constraints forbid actually expanding the arrays —
frequencies can be up to ~1e9, so you must operate on the compressed form directly.)

Key constraints: 1 <= encoded1.length, encoded2.length <= 1e5;
encoded[i] = [val, freq], 1 <= val <= 1e4, 1 <= freq <= 1e9; both decode to equal length.

Worked example:
  Input:  encoded1 = [[1,3],[2,1],[3,2]], encoded2 = [[2,3],[3,3]]
  nums1 = [1,1,1,2,3,3], nums2 = [2,2,2,3,3,3], prodNums = [2,2,2,6,9,9]
  Output: [[2,3],[6,1],[9,2]]

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The literal definition expands both arrays into full nums1 and nums2, multiplies index
by index into prodNums, then runs a single pass to re-compress equal adjacent values.
That is O(N) time and O(N) space where N is the decoded length. Since frequencies can
reach 1e9 and there can be 1e5 segments, N can be astronomically large, so this both
times out and blows up memory. It is correct but infeasible under the constraints.

--- OPTIMAL (how I'd explain it in an interview) ---
Walk both encoded arrays with two pointers i and j over their segments. At each step the
overlap of the current segments has length = min(remaining freq of seg1, remaining freq
of seg2), and its product value is val1 * val2. I consume that overlap from both segments
(decrement the larger-remaining one by the overlap, advance whichever hit zero). I append
[product, overlap] to the result, but if the product equals the previous appended product
I just add to its frequency instead, guaranteeing minimum length. This is O(n1 + n2) time
because each pointer advances at most through all its segments, and O(output) space.
*/

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

class ProductOfTwoRunLengthEncodedArrays {

    public List<List<Integer>> findRLEArray(int[][] encoded1, int[][] encoded2) {
        List<List<Integer>> result = new ArrayList<>();
        int i = 0, j = 0;                 // pointers into encoded1 / encoded2 segments
        // remaining frequency available in the current segment of each array
        int freq1 = encoded1[0][1];
        int freq2 = encoded2[0][1];

        while (i < encoded1.length && j < encoded2.length) {
            // product value for the overlapping run of the two current segments
            int product = encoded1[i][0] * encoded2[j][0];
            // the overlap length we can consume from both segments right now
            int overlap = Math.min(freq1, freq2);

            // Merge with previous run if same product -> keeps output minimal length.
            if (!result.isEmpty() && result.get(result.size() - 1).get(0) == product) {
                List<Integer> last = result.get(result.size() - 1);
                last.set(1, last.get(1) + overlap);
            } else {
                result.add(new ArrayList<>(Arrays.asList(product, overlap)));
            }

            // Consume the overlap from both segments.
            freq1 -= overlap;
            freq2 -= overlap;

            // Whichever segment is exhausted, advance its pointer and reload its freq.
            if (freq1 == 0 && ++i < encoded1.length) freq1 = encoded1[i][1];
            if (freq2 == 0 && ++j < encoded2.length) freq2 = encoded2[j][1];
        }
        return result;
    }

    public static void main(String[] args) {
        ProductOfTwoRunLengthEncodedArrays sol = new ProductOfTwoRunLengthEncodedArrays();

        // Example 1 -> expects [[2,3],[6,1],[9,2]]
        int[][] e1 = {{1, 3}, {2, 1}, {3, 2}};
        int[][] e2 = {{2, 3}, {3, 3}};
        System.out.println("Test 1: " + sol.findRLEArray(e1, e2));

        // Example 2 -> expects [[6,6]]
        int[][] e3 = {{1, 3}, {2, 3}};
        int[][] e4 = {{6, 3}, {3, 3}};
        System.out.println("Test 2: " + sol.findRLEArray(e3, e4));
    }
}

/* COMPLEXITY: Time O(n1 + n2), Space O(output) for the result list (O(1) extra working).
   TIPS/GOTCHAS: Never expand the arrays (freq up to 1e9). Always merge with the previous
   run when products match, or you'll fail the "minimum length" requirement. */
