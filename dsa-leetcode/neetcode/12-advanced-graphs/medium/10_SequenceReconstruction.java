/*
Problem 10: Sequence Reconstruction  [Advanced Graphs | Medium]
LeetCode: 444 - https://leetcode.com/problems/sequence-reconstruction/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
You are given a target permutation nums of the integers 1..n, and a list of
sequences (subsequences of nums). Determine whether nums is the ONLY sequence that
can be reconstructed from the given sequences. A sequence can be reconstructed if it
is the unique shortest supersequence consistent with the adjacency constraints
implied by every input sequence. Equivalently: nums must be the UNIQUE valid
topological order of the graph built from consecutive pairs in the sequences, and
every number 1..n must appear. Return true iff nums is that unique order.
Constraints: n == nums.length; 1 <= n <= 10^4; nums is a permutation of 1..n;
1 <= sequences.length <= 10^4; each sequences[i] uses values in 1..n.
Example:
  Input: nums = [1,2,3], sequences = [[1,2],[1,3]]
  Output: false  (both [1,2,3] and [1,3,2] are consistent -> order not unique)
  Input: nums = [1,2,3], sequences = [[1,2],[1,3],[2,3]]
  Output: true   (only [1,2,3] is consistent)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Enumerate all valid topological orderings of the constraint graph and check that
exactly one exists and equals nums. Enumerating all topological sorts is exponential
in the worst case, so this is infeasible for n up to 10^4.

--- OPTIMAL (how I'd explain it in an interview) ---
Build a DAG from each consecutive pair in every sequence (edge a->b) and track
indegrees. Run Kahn's BFS topological sort. The order is UNIQUE iff at EVERY step
the queue holds exactly ONE node with indegree 0 (if ever two are available, the
order is ambiguous -> false). Also verify the popped node matches nums at that
position, all n numbers were seen, and we process exactly n nodes (no cycle). If all
checks pass, nums is the unique reconstruction. Complexity O(V + E).
*/

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;

class SequenceReconstruction {

    public boolean sequenceReconstruction(int[] nums, List<List<Integer>> sequences) {
        int n = nums.length;
        List<Integer>[] adj = new List[n + 1]; // values 1..n
        for (int i = 1; i <= n; i++) adj[i] = new ArrayList<>();
        int[] indegree = new int[n + 1];
        boolean[] seen = new boolean[n + 1]; // which values actually appear

        // Build the DAG from consecutive pairs in every input sequence.
        for (List<Integer> seq : sequences) {
            for (int i = 0; i < seq.size(); i++) {
                int v = seq.get(i);
                if (v < 1 || v > n) return false; // value out of range
                seen[v] = true;
                if (i > 0) {
                    int u = seq.get(i - 1);
                    adj[u].add(v);     // edge u -> v
                    indegree[v]++;
                }
            }
        }
        // Every number 1..n must appear in some sequence.
        for (int i = 1; i <= n; i++) if (!seen[i]) return false;

        // Kahn's BFS topological sort with a UNIQUENESS check.
        Queue<Integer> q = new ArrayDeque<>();
        for (int i = 1; i <= n; i++) if (indegree[i] == 0) q.offer(i);

        int idx = 0;
        while (!q.isEmpty()) {
            if (q.size() > 1) return false;      // ambiguity -> more than one valid order
            int node = q.poll();
            if (node != nums[idx++]) return false; // must match target order
            for (int next : adj[node]) {
                if (--indegree[next] == 0) q.offer(next);
            }
        }
        // Processed all n nodes in the unique order -> true.
        return idx == n;
    }

    private static List<List<Integer>> seqs(int[][] arr) {
        List<List<Integer>> res = new ArrayList<>();
        for (int[] a : arr) {
            List<Integer> l = new ArrayList<>();
            for (int v : a) l.add(v);
            res.add(l);
        }
        return res;
    }

    public static void main(String[] args) {
        SequenceReconstruction sol = new SequenceReconstruction();
        System.out.println(sol.sequenceReconstruction(
                new int[]{1, 2, 3}, seqs(new int[][]{{1, 2}, {1, 3}}))); // false
        System.out.println(sol.sequenceReconstruction(
                new int[]{1, 2, 3}, seqs(new int[][]{{1, 2}, {1, 3}, {2, 3}}))); // true
    }
}

/* COMPLEXITY: Time O(V + E), Space O(V + E).
   TIPS/GOTCHAS: Kahn's with a queue-size==1 check at every step => unique topo order.
   Must verify all 1..n appear and the popped order matches nums; size>1 means ambiguity. */
