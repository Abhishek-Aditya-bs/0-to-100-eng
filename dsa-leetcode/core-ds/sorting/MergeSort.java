/*
 * PROBLEM:
 *   Sort an int[] in ascending order using a divide-and-conquer strategy
 *   that recursively splits, sorts, and merges subarrays.
 *
 * APPROACH:
 *   - Recursively split the array at the midpoint until subarrays are size 1.
 *   - A size-1 subarray is trivially sorted (base case).
 *   - Merge two sorted halves into one sorted run via a temp buffer.
 *   - During merge, take from the left half on ties to preserve stability.
 *   - Unwinding the recursion yields a fully sorted array.
 *
 * COMPLEXITY:
 *   Time  - best/average/worst all O(n log n).
 *   Space - O(n) for the merge buffer. Stable, not in-place.
 */
public class MergeSort {

    static void sort(int[] a) {
        if (a.length < 2) return;
        mergeSort(a, 0, a.length - 1);
    }

    private static void mergeSort(int[] a, int lo, int hi) {
        if (lo >= hi) return;                 // base case: 0 or 1 element
        int mid = lo + (hi - lo) / 2;
        mergeSort(a, lo, mid);
        mergeSort(a, mid + 1, hi);
        merge(a, lo, mid, hi);
    }

    // Merge sorted halves a[lo..mid] and a[mid+1..hi].
    private static void merge(int[] a, int lo, int mid, int hi) {
        int[] tmp = new int[hi - lo + 1];
        int i = lo, j = mid + 1, k = 0;
        while (i <= mid && j <= hi) {
            // <= keeps equal elements in original order (stable).
            if (a[i] <= a[j]) tmp[k++] = a[i++];
            else              tmp[k++] = a[j++];
        }
        while (i <= mid) tmp[k++] = a[i++];
        while (j <= hi)  tmp[k++] = a[j++];
        System.arraycopy(tmp, 0, a, lo, tmp.length);
    }

    public static void main(String[] args) {
        int[] arr = {9, 3, 7, 1, 8, 2, 6, 5, 4};
        System.out.println("Before: " + java.util.Arrays.toString(arr));
        sort(arr);
        System.out.println("After:  " + java.util.Arrays.toString(arr));
    }
}
