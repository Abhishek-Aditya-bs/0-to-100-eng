/*
 * PROBLEM:
 *   A singly linked list of nodes where each node points only to the next,
 *   giving O(1) head insertion and a flexible sequence without contiguous memory.
 *
 * APPROACH:
 *   - Node holds a value and a `next` reference; we track head, tail, and size.
 *   - addFront prepends in O(1); addBack appends via the tail pointer in O(1).
 *   - get(index) walks from head; removeFront pops head in O(1).
 *   - removeBack must find the second-to-last node, so it walks the list.
 *   - contains scans linearly comparing values.
 *
 * COMPLEXITY:
 *   addFront/addBack/removeFront: O(1). get/contains/removeBack: O(n). Space: O(n).
 */
public class SinglyLinkedList {
    private static class Node {
        int val;
        Node next;
        Node(int val) { this.val = val; }
    }

    private Node head, tail;
    private int size;

    public int size() { return size; }

    public void addFront(int val) {
        Node node = new Node(val);
        node.next = head;
        head = node;
        if (tail == null) tail = node;
        size++;
    }

    public void addBack(int val) {
        Node node = new Node(val);
        if (tail == null) head = tail = node;
        else { tail.next = node; tail = node; }
        size++;
    }

    public int get(int index) {
        if (index < 0 || index >= size)
            throw new IndexOutOfBoundsException("index " + index);
        Node cur = head;
        for (int i = 0; i < index; i++) cur = cur.next;
        return cur.val;
    }

    public int removeFront() {
        if (head == null) throw new IllegalStateException("empty list");
        int val = head.val;
        head = head.next;
        if (head == null) tail = null;
        size--;
        return val;
    }

    public int removeBack() {
        if (head == null) throw new IllegalStateException("empty list");
        if (head == tail) { int v = head.val; head = tail = null; size--; return v; }
        Node cur = head;
        while (cur.next != tail) cur = cur.next;
        int val = tail.val;
        cur.next = null;
        tail = cur;
        size--;
        return val;
    }

    public boolean contains(int val) {
        for (Node cur = head; cur != null; cur = cur.next)
            if (cur.val == val) return true;
        return false;
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder("[");
        for (Node cur = head; cur != null; cur = cur.next) {
            sb.append(cur.val);
            if (cur.next != null) sb.append(", ");
        }
        return sb.append("]").toString();
    }

    public static void main(String[] args) {
        SinglyLinkedList list = new SinglyLinkedList();
        list.addBack(2);
        list.addBack(3);
        list.addFront(1); // -> [1, 2, 3]
        System.out.println("list: " + list + " size=" + list.size());
        System.out.println("get(1): " + list.get(1));
        System.out.println("contains(3): " + list.contains(3));
        System.out.println("contains(9): " + list.contains(9));
        System.out.println("removeFront: " + list.removeFront());
        System.out.println("removeBack: " + list.removeBack());
        System.out.println("list now: " + list + " size=" + list.size());
    }
}
