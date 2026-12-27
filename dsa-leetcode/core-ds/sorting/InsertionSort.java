/*
 * PROBLEM:
 *   Sort an int[] in ascending order by building a sorted prefix one
 *   element at a time, inserting each new element into its correct spot.
 *
 * APPROACH:
 *   - Treat index 0 as an already-sorted subarray of size 1.
 *   - For each element from index 1 onward, hold it as `key`.
 *   - Shift larger elements in the sorted prefix one slot to the right.
 *   - Drop `key` into the gap created by the shifting.
 *   - Repeat until the whole array is one sorted prefix.
 *
 * COMPLEXITY:
 *   Time  - best O(n) (already sorted), average O(n^2), worst O(n^2).
 *   Space - O(1). In-place and stable.
 */
public class InsertionSort {

    static void sort(int[] a) {
        for (int i = 1; i < a.length; i++) {
            int key = a[i];
            int j = i - 1;
            // Shift elements greater than key to the right.
            while (j >= 0 && a[j] > key) {
                a[j + 1] = a[j];
                j--;
            }
            a[j + 1] = key;
        }
    }

    public static void main(String[] args) {
        int[] arr = {9, 3, 7, 1, 8, 2, 6, 5, 4};
        System.out.println("Before: " + java.util.Arrays.toString(arr));
        sort(arr);
        System.out.println("After:  " + java.util.Arrays.toString(arr));
    }
}
