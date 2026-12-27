/*
 * PROBLEM:
 *   Sort an int[] in ascending order using divide-and-conquer that
 *   partitions around a pivot, then recursively sorts each side.
 *
 * APPROACH:
 *   - Uses the LOMUTO partition scheme (pivot = last element).
 *   - Walk the range, swapping smaller-than-pivot elements to the front.
 *   - Place the pivot at its final sorted index after partitioning.
 *   - Recurse on the left and right partitions around the pivot.
 *   - Elements equal to the pivot may move, so the sort is not stable.
 *
 * COMPLEXITY:
 *   Time  - best/average O(n log n), worst O(n^2) (bad pivots).
 *   Space - O(log n) recursion stack. In-place, not stable.
 */
public class QuickSort {

    static void sort(int[] a) {
        quickSort(a, 0, a.length - 1);
    }

    private static void quickSort(int[] a, int lo, int hi) {
        if (lo >= hi) return;
        int p = partition(a, lo, hi);
        quickSort(a, lo, p - 1);
        quickSort(a, p + 1, hi);
    }

    // Lomuto partition: pivot is a[hi]; returns pivot's final index.
    private static int partition(int[] a, int lo, int hi) {
        int pivot = a[hi];
        int i = lo - 1;                 // boundary of "smaller" region
        for (int j = lo; j < hi; j++) {
            if (a[j] < pivot) {
                i++;
                swap(a, i, j);
            }
        }
        swap(a, i + 1, hi);             // move pivot into place
        return i + 1;
    }

    private static void swap(int[] a, int x, int y) {
        int t = a[x];
        a[x] = a[y];
        a[y] = t;
    }

    public static void main(String[] args) {
        int[] arr = {9, 3, 7, 1, 8, 2, 6, 5, 4};
        System.out.println("Before: " + java.util.Arrays.toString(arr));
        sort(arr);
        System.out.println("After:  " + java.util.Arrays.toString(arr));
    }
}
