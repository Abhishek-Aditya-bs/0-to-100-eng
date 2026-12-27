/*
Problem 06: Find in Mountain Array  [Binary Search | Hard]
LeetCode: 1095 - https://leetcode.com/problems/find-in-mountain-array/

--- PROBLEM STATEMENT ---
You are given a "mountain array": there is a peak index p with
  arr[0] < arr[1] < ... < arr[p] > arr[p+1] > ... > arr[n-1].
Using only the MountainArray interface (.get(i) and .length(), with .get() calls limited),
return the minimum index whose value equals target, or -1 if it does not exist.
Constraints:
  3 <= arr.length <= 10^4, 0 <= target <= 10^9, 0 <= arr[i] <= 10^9
  You may call MountainArray.get at most 100 times.
Example:
  Input: arr = [1,2,3,4,5,3,1], target = 3
  Output: 2   (the smaller of the two indices, 2 and 5, holding value 3)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
The naive approach scans the array left to right calling .get(i) on every index and returns
the first match. That is O(n) time and uses O(n) get() calls. With the strict 100-call cap
and n up to 10^4 this exceeds the budget, so a linear scan is not allowed here.

--- OPTIMAL (how I'd explain it in an interview) ---
Three binary searches, each O(log n). First, find the peak: compare arr[mid] with arr[mid+1];
if increasing the peak is to the right, else it is at mid or left. Second, binary search the
strictly INCREASING left side [0, peak] in ascending order for the target. If found there,
that is automatically the smallest index, so return it. Otherwise binary search the strictly
DECREASING right side [peak+1, n-1] using reversed comparisons. Cache get() results in
locals so each comparison reuses values and we stay well under the 100-call limit.
*/

class FindInMountainArray {

    // Provided-style interface; here backed by a plain int[] so the file runs standalone.
    interface MountainArray {
        int get(int index);
        int length();
    }

    static class ArrayMountain implements MountainArray {
        private final int[] a;
        ArrayMountain(int[] a) { this.a = a; }
        public int get(int index) { return a[index]; }
        public int length() { return a.length; }
    }

    public static int findInMountainArray(int target, MountainArray arr) {
        int n = arr.length();

        // Step 1: locate the peak (max element) via binary search.
        int lo = 0, hi = n - 1;
        while (lo < hi) {
            int mid = lo + (hi - lo) / 2;
            if (arr.get(mid) < arr.get(mid + 1)) {
                lo = mid + 1;   // still ascending, peak is to the right
            } else {
                hi = mid;       // descending (or at peak), peak is at mid or left
            }
        }
        int peak = lo;

        // Step 2: search the strictly increasing left side [0, peak] -- smallest index wins.
        int idx = binarySearch(arr, target, 0, peak, true);
        if (idx != -1) return idx;

        // Step 3: search the strictly decreasing right side (peak, n-1].
        return binarySearch(arr, target, peak + 1, n - 1, false);
    }

    // ascending=true: array increases; false: array decreases.
    private static int binarySearch(MountainArray arr, int target, int lo, int hi, boolean ascending) {
        while (lo <= hi) {
            int mid = lo + (hi - lo) / 2;
            int val = arr.get(mid);
            if (val == target) return mid;
            boolean goRight = ascending ? (val < target) : (val > target);
            if (goRight) lo = mid + 1;
            else hi = mid - 1;
        }
        return -1;
    }

    public static void main(String[] args) {
        MountainArray m1 = new ArrayMountain(new int[]{1,2,3,4,5,3,1});
        System.out.println(findInMountainArray(3, m1)); // 2

        MountainArray m2 = new ArrayMountain(new int[]{0,1,2,4,2,1});
        System.out.println(findInMountainArray(3, m2)); // -1
    }
}

/* COMPLEXITY: Time O(log n), Space O(1); ~3 log n get() calls, well under 100.
TIPS/GOTCHAS: Search the ascending side first so the FIRST match is the smallest index.
Flip the comparison direction on the descending side; cache get() to save calls. */
