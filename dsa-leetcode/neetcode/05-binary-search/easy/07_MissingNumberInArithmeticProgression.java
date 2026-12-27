/*
Problem 07: Missing Number In Arithmetic Progression  [Binary Search | Easy]
LeetCode: 1228 - https://leetcode.com/problems/missing-number-in-arithmetic-progression/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
In some array arr, the values were in arithmetic progression: the differences
arr[i+1] - arr[i] are all equal for every valid i. One value was removed from arr
that was NOT the first or last value. Given the resulting array arr, return the
removed value. The input is guaranteed to be a valid such array.

Constraints:
  3 <= arr.length <= 1000
  0 <= arr[i] <= 10^5
  The array is guaranteed valid (exactly one interior value removed).

Example:
  Input:  arr = [5, 7, 11, 13]
  Output: 9
  Explanation: the original progression was [5, 7, 9, 11, 13]; 9 was removed.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The original full progression had arr.length + 1 elements with a common difference
d = (last - first) / arr.length. The naive scan walks the array tracking the expected
value (starting at arr[0] and adding d each step) and returns the first expected value
that does not match the actual element. This is O(n) time and O(1) space - perfectly
fine for n <= 1000, but it does not exploit the monotonic "gap is on one side" structure.

--- OPTIMAL (how I'd explain it in an interview) ---
The common difference of the original sequence is d = (arr[last] - arr[0]) / n where
n = arr.length (n equals the number of gaps in the original length-(n+1) array). The
correct value at index i should be arr[0] + i*d. Up to the missing point arr[i] matches
this expected value; after it, every element is shifted by one. That boolean condition
"arr[mid] == arr[0] + mid*d" is monotone (true...true,false...false), so I binary search
for the first index where it breaks; the missing value is arr[0] + index*d. O(log n).
Note: d can be negative (decreasing progression); integer division by n is exact here.
*/

class MissingNumberInArithmeticProgression {

    public int missingNumber(int[] arr) {
        int n = arr.length;                          // number of present elements
        int d = (arr[n - 1] - arr[0]) / n;           // common diff of the ORIGINAL (n gaps)

        // If d == 0 every value is equal and no interior value differs; the missing
        // value is simply arr[0] (all entries identical).
        if (d == 0) {
            return arr[0];
        }

        int lo = 0;
        int hi = n - 1;
        // Binary search for the first index whose actual value != expected value.
        while (lo < hi) {
            int mid = lo + (hi - lo) / 2;
            int expected = arr[0] + mid * d;          // value if nothing were missing
            if (arr[mid] == expected) {               // gap is to the right of mid
                lo = mid + 1;
            } else {                                  // mid already shifted; gap at/left of mid
                hi = mid;
            }
        }
        // 'lo' is the first shifted index; the missing value sits just before it.
        return arr[0] + lo * d;
    }

    public static void main(String[] args) {
        MissingNumberInArithmeticProgression sol = new MissingNumberInArithmeticProgression();
        System.out.println(sol.missingNumber(new int[]{5, 7, 11, 13})); // 9
        System.out.println(sol.missingNumber(new int[]{15, 13, 9}));     // 11 (orig 15,13,11,9)
    }
}

/* COMPLEXITY: Time O(log n), Space O(1).
   TIPS/GOTCHAS: divide by n=arr.length (the original had n+1 elements / n gaps), not n-1; handle d==0 and negative d. */
