/*
 * PROBLEM:
 *   A double-ended queue supporting O(1) insertion and removal at both ends,
 *   useful for sliding-window, work-stealing, and undo/redo style problems.
 *
 * APPROACH:
 *   - Back it with a circular array plus `head`, `tail`, and `size`.
 *   - addFirst moves head back one slot (mod capacity); addLast writes at tail.
 *   - removeFirst/removeLast advance/retreat the respective pointer.
 *   - peekFirst/peekLast read the end elements without mutating.
 *   - When full, resize() copies elements into a 2x array in logical order.
 *
 * COMPLEXITY:
 *   add/remove/peek at both ends: O(1) amortized (O(n) on resize). Space: O(n).
 */
public class Deque {
    private Object[] data;
    private int head; // index of first element
    private int tail; // index one past last element
    private int size;

    public Deque() {
        data = new Object[8];
        head = tail = size = 0;
    }

    public int size() { return size; }
    public boolean isEmpty() { return size == 0; }

    public void addFirst(Object val) {
        if (size == data.length) resize();
        head = (head - 1 + data.length) % data.length;
        data[head] = val;
        size++;
    }

    public void addLast(Object val) {
        if (size == data.length) resize();
        data[tail] = val;
        tail = (tail + 1) % data.length;
        size++;
    }

    @SuppressWarnings("unchecked")
    public <T> T removeFirst() {
        if (isEmpty()) throw new IllegalStateException("empty deque");
        T val = (T) data[head];
        data[head] = null;
        head = (head + 1) % data.length;
        size--;
        return val;
    }

    @SuppressWarnings("unchecked")
    public <T> T removeLast() {
        if (isEmpty()) throw new IllegalStateException("empty deque");
        tail = (tail - 1 + data.length) % data.length;
        T val = (T) data[tail];
        data[tail] = null;
        size--;
        return val;
    }

    @SuppressWarnings("unchecked")
    public <T> T peekFirst() {
        if (isEmpty()) throw new IllegalStateException("empty deque");
        return (T) data[head];
    }

    @SuppressWarnings("unchecked")
    public <T> T peekLast() {
        if (isEmpty()) throw new IllegalStateException("empty deque");
        return (T) data[(tail - 1 + data.length) % data.length];
    }

    private void resize() {
        Object[] bigger = new Object[data.length * 2];
        for (int i = 0; i < size; i++) bigger[i] = data[(head + i) % data.length];
        data = bigger;
        head = 0;
        tail = size;
    }

    public static void main(String[] args) {
        Deque dq = new Deque();
        dq.addLast(2);
        dq.addLast(3);
        dq.addFirst(1); // front -> [1, 2, 3] <- back
        System.out.println("size: " + dq.size());
        System.out.println("peekFirst: " + dq.<Integer>peekFirst());
        System.out.println("peekLast: " + dq.<Integer>peekLast());
        System.out.println("removeFirst: " + dq.<Integer>removeFirst());
        System.out.println("removeLast: " + dq.<Integer>removeLast());
        System.out.println("peekFirst now: " + dq.<Integer>peekFirst());
        System.out.println("size now: " + dq.size());
    }
}
