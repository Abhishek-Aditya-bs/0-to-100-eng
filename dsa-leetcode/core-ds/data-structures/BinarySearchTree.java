/*
 * PROBLEM:
 *   A binary search tree keeps keys ordered so search, insert, and delete run in
 *   O(h) time, and an in-order walk yields keys in sorted order.
 *
 * APPROACH:
 *   - Each node has a key plus left/right children; left < key < right invariant.
 *   - insert recurses to the correct side, creating a leaf at the bottom.
 *   - search compares and descends left or right until found or null.
 *   - delete handles 0/1 child by splicing, and 2 children via the in-order
 *     successor (smallest key in the right subtree).
 *   - inorder traverses left, node, right.
 *
 * COMPLEXITY:
 *   insert/search/delete: O(h) ~ O(log n) balanced, O(n) worst (skewed). Space: O(n).
 */
import java.util.ArrayList;
import java.util.List;

public class BinarySearchTree {
    private static class Node {
        int key;
        Node left, right;
        Node(int key) { this.key = key; }
    }

    private Node root;

    public void insert(int key) { root = insert(root, key); }

    private Node insert(Node node, int key) {
        if (node == null) return new Node(key);
        if (key < node.key) node.left = insert(node.left, key);
        else if (key > node.key) node.right = insert(node.right, key);
        // equal keys ignored (set semantics)
        return node;
    }

    public boolean search(int key) {
        Node cur = root;
        while (cur != null) {
            if (key == cur.key) return true;
            cur = key < cur.key ? cur.left : cur.right;
        }
        return false;
    }

    public void delete(int key) { root = delete(root, key); }

    private Node delete(Node node, int key) {
        if (node == null) return null;
        if (key < node.key) node.left = delete(node.left, key);
        else if (key > node.key) node.right = delete(node.right, key);
        else {
            if (node.left == null) return node.right;
            if (node.right == null) return node.left;
            Node succ = node.right;            // in-order successor
            while (succ.left != null) succ = succ.left;
            node.key = succ.key;
            node.right = delete(node.right, succ.key);
        }
        return node;
    }

    public List<Integer> inorder() {
        List<Integer> out = new ArrayList<>();
        inorder(root, out);
        return out;
    }

    private void inorder(Node node, List<Integer> out) {
        if (node == null) return;
        inorder(node.left, out);
        out.add(node.key);
        inorder(node.right, out);
    }

    public static void main(String[] args) {
        BinarySearchTree bst = new BinarySearchTree();
        int[] keys = {50, 30, 70, 20, 40, 60, 80};
        for (int k : keys) bst.insert(k);
        System.out.println("inorder: " + bst.inorder());
        System.out.println("search(40): " + bst.search(40));
        System.out.println("search(45): " + bst.search(45));
        bst.delete(20);                 // leaf
        bst.delete(30);                 // one child
        bst.delete(50);                 // two children (root)
        System.out.println("after deletes (20,30,50): " + bst.inorder());
    }
}
