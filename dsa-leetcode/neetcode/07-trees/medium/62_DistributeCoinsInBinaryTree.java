/*
Problem 62: Distribute Coins in Binary Tree  [Trees | Medium]
LeetCode: 979 - https://leetcode.com/problems/distribute-coins-in-binary-tree/

--- PROBLEM STATEMENT ---
You are given the root of a binary tree with N nodes, where each node has node.val
coins. There are N coins in total across the tree. In one move, you may move one coin
from a node to one of its adjacent nodes (parent or child). Return the minimum number
of moves required so that every node has exactly one coin.

Constraints:
 - Number of nodes N is in [1, 100]; 0 <= node.val <= N; the sum of all node.val == N.

Example:
  Input:  root = [3,0,0]      (root has 3 coins, two children have 0)
  Output: 2
  Explanation: Move one coin to the left child and one coin to the right child.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
You might try to simulate shuffling coins around — repeatedly find a node with surplus
and push a coin toward a node with a deficit, counting each hop. Modeling this as a flow
or doing repeated rebalancing passes is hard to bound and easy to get wrong; a naive
simulation could be exponential or at least messy O(N^2) and gives no clean argument for
optimality.

--- OPTIMAL (how I'd explain it in an interview) ---
Think in terms of edge flow. For any subtree, the number of coins that must cross the
edge to its parent equals |coins_in_subtree - nodes_in_subtree|: if a subtree has surplus
it pushes coins up, if a deficit it pulls coins down, and either way each coin crossing
the edge is one move. Do a post-order DFS returning the "balance" (coins - nodes) of each
subtree; the total answer is the sum of |balance| over all children edges. Single O(N)
pass, O(H) space.
*/

class DistributeCoinsInBinaryTree {

    static class TreeNode {
        int val;
        TreeNode left, right;
        TreeNode(int v) { val = v; }
    }

    private int moves; // accumulates absolute flow across every edge

    public int distributeCoins(TreeNode root) {
        moves = 0;
        balance(root);
        return moves;
    }

    // Returns net balance of this subtree = (total coins) - (total nodes).
    // Positive => surplus pushed up; negative => deficit pulled down.
    private int balance(TreeNode node) {
        if (node == null) return 0;

        int left = balance(node.left);   // balance flowing across left edge
        int right = balance(node.right); // balance flowing across right edge

        // Every coin crossing the left/right edge (in either direction) is one move.
        moves += Math.abs(left) + Math.abs(right);

        // This subtree's balance: its own (val - 1) plus what its children owe/give.
        return node.val - 1 + left + right;
    }

    public static void main(String[] args) {
        DistributeCoinsInBinaryTree sol = new DistributeCoinsInBinaryTree();

        // Example 1:  [3,0,0] -> 2
        TreeNode a = new TreeNode(3);
        a.left = new TreeNode(0);
        a.right = new TreeNode(0);
        System.out.println("Example 1 -> " + sol.distributeCoins(a)); // 2

        // Example 2:  [0,3,0] -> 3   (root 0, left child 3, right child 0)
        //   Move 2 coins from the left child up to the root (2 moves), then 1 of
        //   those coins from the root to the right child (1 move) => 3 total.
        TreeNode b = new TreeNode(0);
        b.left = new TreeNode(3);
        b.right = new TreeNode(0);
        System.out.println("Example 2 -> " + sol.distributeCoins(b)); // 3
    }
}

/* COMPLEXITY: Time O(N), Space O(H) recursion stack.
   TIPS/GOTCHAS: The answer is the sum of |subtree balance| over edges, NOT the balance
   itself. Take Math.abs of each child's returned balance when adding to the move count,
   but propagate the SIGNED balance upward. */
