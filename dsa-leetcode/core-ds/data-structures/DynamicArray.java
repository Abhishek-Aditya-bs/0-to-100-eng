/*
 * PROBLEM:
 *   A resizable array (like ArrayList) backed by a fixed-size array that grows
 *   automatically, giving O(1) amortized appends with random access.
 *
 * APPROACH:
 *   - Keep an Object[] buffer plus a `size` counter for logical length.
 *   - add() appends at index `size`; if full, grow() doubles capacity.
 *   - get/set do bounds-checked random access in O(1).
 *   - remove() shifts later elements left by one to fill the gap.
 *   - grow() allocates a new array (2x) and copies existing elements over.
 *
 * COMPLEXITY:
 *   get/set: O(1). add: O(1) amortized (O(n) on resize).
 *   remove: O(n) due to shifting. Space: O(n).
 */
public class DynamicArray {
    private Object[] data;
    private int size;

    public DynamicArray() {
        data = new Object[4];
        size = 0;
    }

    public int size() { return size; }

    public void add(Object val) {
        if (size == data.length) grow();
        data[size++] = val;
    }

    @SuppressWarnings("unchecked")
    public <T> T get(int index) {
        checkBounds(index);
        return (T) data[index];
    }

    public void set(int index, Object val) {
        checkBounds(index);
        data[index] = val;
    }

    @SuppressWarnings("unchecked")
    public <T> T remove(int index) {
        checkBounds(index);
        T removed = (T) data[index];
        for (int i = index; i < size - 1; i++) data[i] = data[i + 1];
        data[--size] = null; // avoid loitering reference
        return removed;
    }

    private void grow() {
        Object[] bigger = new Object[data.length * 2];
        System.arraycopy(data, 0, bigger, 0, size);
        data = bigger;
    }

    private void checkBounds(int index) {
        if (index < 0 || index >= size)
            throw new IndexOutOfBoundsException("index " + index + " size " + size);
    }

    public static void main(String[] args) {
        DynamicArray arr = new DynamicArray();
        for (int i = 1; i <= 5; i++) arr.add(i * 10); // triggers a resize
        System.out.println("size after 5 adds: " + arr.size());
        System.out.println("get(2): " + arr.<Integer>get(2));
        arr.set(2, 99);
        System.out.println("after set(2,99), get(2): " + arr.<Integer>get(2));
        System.out.println("remove(0): " + arr.<Integer>remove(0));
        System.out.print("contents: ");
        for (int i = 0; i < arr.size(); i++) System.out.print(arr.<Integer>get(i) + " ");
        System.out.println("\nsize: " + arr.size());
    }
}
