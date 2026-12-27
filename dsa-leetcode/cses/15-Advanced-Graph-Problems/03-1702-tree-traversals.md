# 03. Tree Traversals

> **CSES 1702** · [Task page](https://cses.fi/problemset/task/1702)
> **Difficulty** ★★★☆☆ · **Pattern** Preorder/inorder split + index map
> **LeetCode cousin** Construct Binary Tree from Preorder and Inorder
> Traversal (LC 105), with `n` raised until recursion is a liability
> **Harness** FastIO required

---

## 1. The problem

A binary tree has `n` nodes labelled `1 … n`, all distinct. You are
given its **preorder** and **inorder** traversals. Print its
**postorder** traversal.

**Input.** First line `n`. Second line the preorder. Third the inorder.

**Output.** One line: the `n` labels in postorder.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 10⁵` |
| labels | a permutation of `1 … n` |
| Limits | 1.00 s · 512 MB |

**Example.**

```
Input
5
5 3 2 1 4
3 5 1 2 4

Output
3 1 4 2 5
```

The only tree fitting both lines is root `5` with left child `3` and
right child `2`, and `2` has children `1` and `4`. Read it left-root-
right and you get `3 5 1 2 4`; read it left-right-root and you get
`3 1 4 2 5`.

---

## 2. What is really being asked

**Preorder tells you *who* the root is; inorder tells you *where* it
splits.** Preorder is `root, left-block, right-block`, so entry one is
the root. Inorder is `left-block, root, right-block`, so locating the
root inside it cuts the node set in two. Both blocks stay contiguous
in both arrays — that is why index windows suffice.

**The size is the bridge.** Once the left block has `ls` nodes in
inorder, it occupies exactly the next `ls` slots of preorder. That one
number lines the two arrays up.

**Composed idea: divide-and-conquer on index windows + an O(1)
label → inorder-index table.** The recursion is the classic part; the
table is what turns the search for the split point from a scan into an
array read, and it only exists because the labels are a permutation of
`1 … n`. Drop either half and you have an `O(n²)` solution.

**And you never need a tree object.** Postorder is `left, right, root`
— reverse that and you get `root, right, left`, which is a
*preorder-shaped* walk. A plain stack does preorder-shaped walks with
no "have I finished my children yet" bookkeeping. Emit in that order,
reverse the buffer, done.

---

## 3. Brute force

The interview answer: "recurse. Take `pre[p]` as the root, scan the
inorder window for it, split, recurse left and right, append the root
last." Correct, and it is the definition.

**Cost.** Time `O(n²)` worst case, space `O(n)` plus the call stack.

```
skewed tree (a left chain): root is at the far end of every
window, so the scan costs n, n-1, n-2, …
total = n(n+1)/2 ≈ 5·10⁹ comparisons at n = 10⁵
Java does ~10⁸ simple ops/s  ⇒  ~50 s  ⇒  TLE (limit 1.00 s)
```

**But it dies even earlier than that.** A left chain of `10⁵` nodes
recurses `10⁵` frames deep, and the JVM's default ~512 kB stack gives
out around a few tens of thousands — you get `StackOverflowError`, not
`TLE`, and on CSES that is a runtime error you cannot diagnose from
the verdict. This is trap 5 in the toolkit, and it is the reason this
otherwise-Medium problem sits in the advanced set.

---

## 4. Optimal approach

Two fixes, applied together: a position table kills the scan, and an
explicit stack kills the depth.

```
 pre   5  3  2  1  4        in   3  5  1  2  4
       ^                              ^
    root = pre[lo]              k = pos[5] = 1
                               ls = k - inLo = 1

 in   [ 3 ]  5  [ 1  2  4 ]      split at k
       left     right
 pre   5  [ 3 ]  [ 2  1  4 ]     left block = next ls entries
          left    right

            5
           / \
          3   2          postorder  3 1 4 2 5
             / \         emitted as 5 2 4 1 3, then reversed
            1   4
```

**The steps.**

1. Read preorder into `pre[0…n-1]`. Read inorder and immediately
   invert it: `pos[label] = index`. The inorder array itself is never
   needed again.
2. Push the frame `(p = 0, lo = 0, hi = n - 1)` — the whole tree.
3. Pop `(p, lo, hi)`. The subtree's root is `pre[p]`, its inorder
   position is `k = pos[root]`, and its left subtree has
   `ls = k - lo` nodes.
4. Append `root` to a buffer. **This is the reverse of postorder**,
   so it must come before the children, not after.
5. Push the left frame `(p + 1, lo, k - 1)` if it is non-empty, then
   the right frame `(p + 1 + ls, k + 1, hi)` if it is non-empty.
   Right is pushed *second* so it is popped *first*.
6. When the stack drains, print the buffer backwards.

**Invariant.** Every frame on the stack names one subtree twice: the
preorder block starting at `p` and the inorder window `[lo, hi]`
contain the same set of labels, and both have length `hi - lo + 1`.
Step 3 is the only place that needs to be true, and step 5 is the only
place that can break it.

**Why pushing only non-empty frames matters.** With the emptiness
check, exactly one frame is pushed per node, so the stack arrays need
`n + 2` slots. Without it, every leaf pushes two dead frames and you
need `2n`.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int[] pre = new int[n];
        for (int i = 0; i < n; i++) pre[i] = io.nextInt();
        int[] pos = new int[n + 1];       // label -> inorder index
        for (int i = 0; i < n; i++) pos[io.nextInt()] = i;

        // explicit stack of (preStart, inLo, inHi) windows
        int[] sp = new int[n + 2];
        int[] slo = new int[n + 2], shi = new int[n + 2];
        int top = 0;
        sp[0] = 0; slo[0] = 0; shi[0] = n - 1; top = 1;

        int[] rev = new int[n];           // root, right, left order
        int cnt = 0;
        while (top > 0) {
            top--;
            int p = sp[top], lo = slo[top], hi = shi[top];
            int root = pre[p];
            int k = pos[root], ls = k - lo;
            rev[cnt++] = root;
            if (lo <= k - 1) {            // left window, pushed first
                sp[top] = p + 1;
                slo[top] = lo; shi[top] = k - 1;
                top++;
            }
            if (k + 1 <= hi) {            // right: popped first
                sp[top] = p + 1 + ls;
                slo[top] = k + 1; shi[top] = hi;
                top++;
            }
        }

        for (int i = cnt - 1; i >= 0; i--) {   // reverse -> postorder
            io.print(rev[i]);
            io.print(i == 0 ? "\n" : " ");
        }
        io.flush();
    }

    // ---------- reusable harness (00-Java-Toolkit.md §3) ----------
    static class FastIO {
        private final DataInputStream in;
        private final byte[] buf = new byte[1 << 16];
        private int ptr = 0, len = 0;
        private final StringBuilder sb = new StringBuilder();

        FastIO() { in = new DataInputStream(System.in); }

        private int read() throws IOException {
            if (ptr == len) {
                len = in.read(buf, 0, buf.length);
                ptr = 0;
                if (len <= 0) return -1;
            }
            return buf[ptr++];
        }

        int nextInt() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            boolean neg = c == '-';
            if (neg) c = read();
            int x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return neg ? -x : x;
        }

        void print(Object o) { sb.append(o); }

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Recursive + scan | `O(n²)` | `O(n)` stack | `5·10⁹` — SOE / TLE |
| Recursive + `pos[]` | `O(n)` | `O(n)` stack | fast, still SOE |
| Iterative + `pos[]` | `O(n)` | `O(n)` | `~10⁵` — instant |

Measured locally on a left chain of `10⁵` nodes — the case that
overflows the recursive version — `0.10 s` including JVM startup.

---

## 7. Gotchas

- **`StackOverflowError` is the real failure mode, not `TLE`.** Fix it
  with the explicit stack (toolkit fix B) or, if you insist on
  recursion, `new Thread(null, Main::solve, "main", 1 << 26)`
  (fix A). This file uses the explicit stack.
- **`pos` is indexed by label, so it needs `n + 1` slots**, and it
  only works because the labels are exactly `1 … n`. If the statement
  ever allowed arbitrary labels this becomes a `HashMap` — and then
  trap 6 bites.
- **`ls = k - lo`, not `k`.** Using the absolute inorder index instead
  of the offset inside the current window is the single most common
  bug here, and it silently produces a valid-looking wrong tree.
- **Push left first.** A stack reverses you. Pushing right first emits
  `root, left, right`, whose reverse is not postorder.
- **`n = 1` must work**: one frame, one label, no children — and the
  reverse loop still owes a trailing newline.
- **One `StringBuilder`, one flush.** `10⁵` `println` calls (trap 2)
  cost more than the algorithm does.

---

## 8. Interview angle

- First probe: "can you do it without building the tree?" Most
  candidates reach for `Node` objects; naming the answer as index
  windows shows you see the arrays, not the picture.
- Follow-up is **inorder + postorder → preorder** (LC 106): root at
  the *end* of the postorder block, left block still lines up by size.
  If they ask for **preorder + postorder**, say the tree is not unique
  unless every node has 0 or 2 children — knowing *that* is the signal.
- The scaling probe is this problem's twist: "your recursion is `O(n)`
  but `n` is `10⁵` — what breaks?" Say stack depth before they do.
- Transfers to LC 105/106/889, and to every divide-and-conquer that is
  cheaper as index windows than as objects — merge sort, segment-tree
  builds, quickselect.
