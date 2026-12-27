/*
Problem 46: Kill Process  [Graphs | Medium]
LeetCode: 582 - https://leetcode.com/problems/kill-process/
LOCKED (LeetCode Premium): statement reconstructed from public sources.

--- PROBLEM STATEMENT ---
You have n processes forming a tree. Each process has a unique PID and a parent PPID; a process
has exactly one parent but may have many children. Exactly one process has PPID = 0 (the root,
no parent). Given parallel lists pid[] and ppid[] (pid[i] has parent ppid[i]) and a value kill,
return the list of all PIDs that get killed: killing a process kills it and ALL of its descendant
processes. Return order does not matter.
Constraints: n >= 1; all PIDs are distinct positive integers; kill is guaranteed to be a valid PID.

Example:
Input: pid = [1,3,10,5], ppid = [3,0,5,3], kill = 5
Output: [5, 10]
Explanation: Tree: 3 -> {1, 5}, 5 -> {10}. Killing 5 also kills its child 10.

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
Without preprocessing, to find a node's children you scan the whole ppid array. Killing then
becomes: maintain a frontier of processes to kill, and for each one rescan all n entries to find
its children, repeat until none remain. That repeated scanning is O(n^2) time in the worst case
(e.g., a degenerate chain) with O(n) space for the result/frontier.

--- OPTIMAL (how I'd explain it in an interview) ---
Build a parent -> list-of-children adjacency map in one O(n) pass over the arrays. Then do a
single BFS (or DFS) starting from the kill PID: pop a process, add it to the result, and enqueue
all of its children from the map. Because each process is visited once, this is O(n) time and
O(n) space. The map turns the repeated "find children" scans into O(1) lookups.
*/

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;

class KillProcess {

    public List<Integer> killProcess(List<Integer> pid, List<Integer> ppid, int kill) {
        // build parent -> children adjacency map in one pass
        Map<Integer, List<Integer>> children = new HashMap<>();
        for (int i = 0; i < pid.size(); i++) {
            children.computeIfAbsent(ppid.get(i), k -> new ArrayList<>()).add(pid.get(i));
        }

        // BFS from the kill node, collecting the whole subtree
        List<Integer> killed = new ArrayList<>();
        Queue<Integer> queue = new ArrayDeque<>();
        queue.add(kill);
        while (!queue.isEmpty()) {
            int proc = queue.poll();
            killed.add(proc);                                   // this process dies
            for (int child : children.getOrDefault(proc, List.of())) {
                queue.add(child);                               // its children die too
            }
        }
        return killed;
    }

    public static void main(String[] args) {
        KillProcess s = new KillProcess();
        System.out.println(s.killProcess(
                Arrays.asList(1, 3, 10, 5), Arrays.asList(3, 0, 5, 3), 5)); // [5, 10]
        System.out.println(s.killProcess(
                Arrays.asList(1), Arrays.asList(0), 1)); // [1]
    }
}

/* COMPLEXITY: Time O(n), Space O(n).
   TIPS/GOTCHAS: Pre-build the parent->children map so child lookups are O(1) instead of rescanning.
   The root has ppid 0. DFS works equally well; order of returned PIDs is unconstrained. */
