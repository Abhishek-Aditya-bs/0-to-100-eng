/*
Problem 02: Find the Index of the Large Integer  [Binary Search | Medium]
LeetCode: 1533 - https://leetcode.com/problems/find-the-index-of-the-large-integer/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
There is a hidden integer array arr where every element is equal EXCEPT one element
which is strictly larger. You cannot read arr directly. Instead you get an ArrayReader:
  int compareSub(int l, int r, int x, int y): returns 1/0/-1 if sum(arr[l..r]) is
      >, ==, or < sum(arr[x..y]). Requires l<=r, x<=y, indices in range.
  int length(): size of arr.
You may call compareSub at most 20 times. Return the index of the largest integer.
Constraints: 2 <= arr.length <= 10^5.
Example:
  Input:  arr = [7,7,7,7,10,7,7,7]
  Output: 4

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Compare each element against a known baseline element one at a time using compareSub on
single-element ranges. The first one that compares greater is the answer. That is O(n)
calls to the reader, which blows past the 20-call budget for large arrays, so it's only
acceptable conceptually, not for the constraints.

--- OPTIMAL (how I'd explain it in an interview) ---
Binary search on the index range. Split the current window into two halves of EQUAL size
(so equal-valued elements cancel out and only the larger one tips the sum). Compare the two
halves: the heavier half must contain the big element, so recurse into it. If the window has
an odd count, leave the middle element out of the comparison; if both halves tie, the middle
element is the answer. This halves the search space each step -> O(log n) reader calls,
comfortably under 20 even for n = 10^5.
*/

class FindTheIndexOfTheLargeInteger {

    // Minimal stand-in for the hidden ArrayReader so the file compiles and runs.
    interface ArrayReader {
        int compareSub(int l, int r, int x, int y);
        int length();
    }

    public int getIndex(ArrayReader reader) {
        int lo = 0, hi = reader.length() - 1;
        while (lo < hi) {
            int count = hi - lo + 1;
            int half = count / 2;          // size of each comparable half
            int leftEnd = lo + half - 1;   // [lo .. leftEnd]
            int rightStart, rightEnd;
            if (count % 2 == 0) {
                // Even: two equal halves cover everything.
                rightStart = leftEnd + 1;
                rightEnd = hi;
            } else {
                // Odd: skip the single middle element, compare the two equal flanks.
                rightStart = leftEnd + 2;  // middle element is at leftEnd+1
                rightEnd = hi;
            }
            int cmp = reader.compareSub(lo, leftEnd, rightStart, rightEnd);
            if (cmp == 0) {
                // Halves tie -> the big element is the skipped middle (only possible when odd).
                return leftEnd + 1;
            } else if (cmp > 0) {
                hi = leftEnd;              // big element in the left half
            } else {
                lo = rightStart;           // big element in the right half
            }
        }
        return lo; // single element left
    }

    public static void main(String[] args) {
        final int[] arr = {7, 7, 7, 7, 10, 7, 7, 7};
        ArrayReader reader = new ArrayReader() {
            public int length() { return arr.length; }
            public int compareSub(int l, int r, int x, int y) {
                long a = 0, b = 0;
                for (int i = l; i <= r; i++) a += arr[i];
                for (int i = x; i <= y; i++) b += arr[i];
                return Long.compare(a, b);
            }
        };
        System.out.println(new FindTheIndexOfTheLargeInteger().getIndex(reader)); // 4
    }
}

/* COMPLEXITY: Time O(log n) reader calls, Space O(1).
   TIPS/GOTCHAS: ALWAYS compare equal-sized halves so equal values cancel; on odd windows
   exclude the middle element and a tie (cmp==0) means that middle is the answer. */
