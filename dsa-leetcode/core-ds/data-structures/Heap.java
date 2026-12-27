/*
 * PROBLEM:
 *   A binary min-heap stored in an array gives O(log n) insert and remove-min
 *   with O(1) access to the smallest element, the basis of priority queues.
 *
 * APPROACH:
 *   - Store the complete tree in an array; for index i, parent=(i-1)/2,
 *     children=2i+1 and 2i+2.
 *   - push appends at the end then heapifyUp: swap with parent while smaller.
 *   - pop swaps root with the last element, removes it, then heapifyDown:
 *     swap root with its smaller child until the heap property holds.
 *   - peek returns the root without removing it.
 *
 * COMPLEXITY:
 *   push/pop: O(log n). peek: O(1). Space: O(n).
 */
import java.util.ArrayList;
import java.util.List;

public class Heap {
    private final List<Integer> data = new ArrayList<>();

    public int size() { return data.size(); }
    public boolean isEmpty() { return data.isEmpty(); }

    public void push(int val) {
        data.add(val);
        heapifyUp(data.size() - 1);
    }

    public int peek() {
        if (isEmpty()) throw new IllegalStateException("empty heap");
        return data.get(0);
    }

    public int pop() {
        if (isEmpty()) throw new IllegalStateException("empty heap");
        int min = data.get(0);
        int last = data.remove(data.size() - 1);
        if (!data.isEmpty()) {
            data.set(0, last);
            heapifyDown(0);
        }
        return min;
    }

    private void heapifyUp(int i) {
        while (i > 0) {
            int parent = (i - 1) / 2;
            if (data.get(i) >= data.get(parent)) break;
            swap(i, parent);
            i = parent;
        }
    }

    private void heapifyDown(int i) {
        int n = data.size();
        while (true) {
            int left = 2 * i + 1, right = 2 * i + 2, smallest = i;
            if (left < n && data.get(left) < data.get(smallest)) smallest = left;
            if (right < n && data.get(right) < data.get(smallest)) smallest = right;
            if (smallest == i) break;
            swap(i, smallest);
            i = smallest;
        }
    }

    private void swap(int a, int b) {
        int tmp = data.get(a);
        data.set(a, data.get(b));
        data.set(b, tmp);
    }

    public static void main(String[] args) {
        Heap heap = new Heap();
        int[] vals = {5, 3, 8, 1, 9, 2};
        for (int v : vals) heap.push(v);
        System.out.println("size: " + heap.size());
        System.out.println("peek (min): " + heap.peek());
        System.out.print("pop order: ");
        while (!heap.isEmpty()) System.out.print(heap.pop() + " ");
        System.out.println();
    }
}
