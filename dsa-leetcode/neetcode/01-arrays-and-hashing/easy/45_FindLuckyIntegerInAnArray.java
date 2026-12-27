/*
Problem 45: Find Lucky Integer in an Array  [Arrays & Hashing | Easy]
LeetCode: 1394 - https://leetcode.com/problems/find-lucky-integer-in-an-array/

--- PROBLEM STATEMENT ---
Given an array of integers arr, a lucky integer is an integer whose frequency in the array is
equal to its own value. Return the largest lucky integer in the array. If there are multiple
lucky integers return the largest of them, and if there is no lucky integer return -1.

Constraints:
  1 <= arr.length <= 500
  1 <= arr[i] <= 500

Example:
  Input:  arr = [1,2,2,3,3,3]
  Output: 3
  (1 appears 1x, 2 appears 2x, 3 appears 3x -> all lucky; largest is 3.)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive idea is, for each distinct value v in the array, to scan the whole array counting how
many times v occurs and check whether that count equals v, tracking the maximum qualifying v.
This nested counting is O(n^2) time and O(1) extra space. It is correct but redundantly recounts
the array for every distinct value.

--- OPTIMAL (how I'd explain it in an interview) ---
I count every value's frequency in a single pass using a frequency array of size 501 (values are
bounded by 500). Then I scan the frequency array; any index i whose stored count equals i is a
lucky integer. By scanning from high to low (or tracking a max), I return the largest such i, or
-1 if none qualifies. This is O(n + k) time and O(k) space.
*/

class FindLuckyIntegerInAnArray {
    public int findLucky(int[] arr) {
        int[] freq = new int[501]; // values are in [1,500]
        // Count occurrences of each value in one pass.
        for (int v : arr) {
            freq[v]++;
        }
        // Scan from largest value down; first value whose frequency == value is the answer.
        for (int v = 500; v >= 1; v--) {
            if (freq[v] == v) {
                return v; // lucky and largest because we scan high to low
            }
        }
        return -1; // no lucky integer found
    }

    public static void main(String[] args) {
        FindLuckyIntegerInAnArray s = new FindLuckyIntegerInAnArray();
        System.out.println(s.findLucky(new int[]{2, 2, 3, 4}));          // 2
        System.out.println(s.findLucky(new int[]{1, 2, 2, 3, 3, 3}));    // 3
        System.out.println(s.findLucky(new int[]{2, 2, 2, 3, 3}));       // -1
    }
}

/* COMPLEXITY: Time O(n + k), Space O(k) with k = 500.  TIPS/GOTCHAS: Scan high-to-low so the
   first match is automatically the largest lucky integer; return -1 when none qualifies. */
