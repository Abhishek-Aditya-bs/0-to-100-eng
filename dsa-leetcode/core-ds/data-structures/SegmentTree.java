/*
 * PROBLEM:
 *   A segment tree answers range-sum queries and point updates over an array in
 *   O(log n), far better than O(n) per query when both operations are frequent.
 *
 * APPROACH:
 *   - Store the tree in an array `tree` of size 2n; leaves at [n, 2n) hold the input.
 *   - build fills leaves then sets each internal node = sum of its two children.
 *   - update writes a leaf, then walks up recomputing parents along the path.
 *   - query(l, r) sums an inclusive range by climbing from the leaves, adding
 *     boundary nodes when the current index is a right/left child.
 *
 * COMPLEXITY:
 *   build: O(n). update/query: O(log n). Space: O(n).
 */
public class SegmentTree {
    private final int n;
    private final long[] tree;

    public SegmentTree(int[] nums) {
        n = nums.length;
        tree = new long[2 * n];
        build(nums);
    }

    private void build(int[] nums) {
        for (int i = 0; i < n; i++) tree[n + i] = nums[i];       // leaves
        for (int i = n - 1; i > 0; i--) tree[i] = tree[2 * i] + tree[2 * i + 1];
    }

    // set value at index to val
    public void update(int index, int val) {
        int i = index + n;
        tree[i] = val;
        for (i /= 2; i >= 1; i /= 2) tree[i] = tree[2 * i] + tree[2 * i + 1];
    }

    // inclusive range sum over [l, r]
    public long query(int l, int r) {
        long sum = 0;
        l += n;
        r += n + 1; // exclusive upper bound
        while (l < r) {
            if ((l & 1) == 1) sum += tree[l++];
            if ((r & 1) == 1) sum += tree[--r];
            l /= 2;
            r /= 2;
        }
        return sum;
    }

    public static void main(String[] args) {
        int[] nums = {1, 2, 3, 4, 5, 6};
        SegmentTree st = new SegmentTree(nums);
        System.out.println("query(0,5) total: " + st.query(0, 5)); // 21
        System.out.println("query(1,3): " + st.query(1, 3));        // 2+3+4 = 9
        st.update(2, 10); // nums[2]: 3 -> 10
        System.out.println("after update(2,10), query(1,3): " + st.query(1, 3)); // 2+10+4 = 16
        System.out.println("query(0,5) total: " + st.query(0, 5));  // 28
    }
}
