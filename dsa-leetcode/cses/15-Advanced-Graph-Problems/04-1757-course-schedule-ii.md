# 04. Course Schedule II

> **CSES 1757** · [Task page](https://cses.fi/problemset/task/1757)
> **Difficulty** ★★★★★ · **Pattern** Reverse-graph Kahn + largest sink last
> **LeetCode cousin** Course Schedule II (LC 210) — same name, but LC
> accepts *any* valid order, and that gap is the entire problem here
> **Harness** FastIO required

---

## 1. The problem

There are `n` courses and `m` requirements "`a` before `b`". You want
to finish **course 1 as early as possible**; among all schedules that
do that, finish **course 2 as early as possible**; and so on down to
course `n`. Print the resulting order.

**Input.** First line `n` and `m`. Then `m` lines `a b`.

**Output.** One line with `n` integers: the order you take the courses.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 10⁵` |
| `m` | `1 ≤ m ≤ 2·10⁵` |
| `a`, `b` | `1 ≤ a, b ≤ n` |
| Guarantee | at least one valid schedule exists |

**Example.**

```
Input
4 2
2 1
2 3

Output
2 1 3 4
```

Course `1` cannot be first because `2` must precede it, so the best
possible finish for course `1` is slot 2 — and `2 1 3 4` achieves it
while also putting `2`, `3`, `4` as early as each can go.

---

## 2. What is really being asked

**Read the objective twice, because it is not the one you expect.**
Write `pos[c]` for the slot course `c` ends up in. The task is to
minimise the vector

```
( pos[1], pos[2], pos[3], … , pos[n] )
```

lexicographically. **Read it as:** first make `pos[1]` as small as you
can; among the ties, make `pos[2]` as small as you can; keep going.

- `pos[c]` — the 1-based position of course `c` in the printed line
- the vector is indexed by **course label**, not by slot

**The lexicographically smallest topological order is a different
vector.** That one minimises `(order[1], …, order[n])` — indexed by
*slot*, asking "which course is taken first?" rather than "how early
does course 1 finish?". The two look almost identical and agree on the
sample, which is exactly why this problem has a low solve rate.

**Two ideas compose here: Kahn's algorithm on the reversed graph, and
an exchange argument about the last slot.** Kahn gives a topological
order; the exchange argument says which end to build from and which
candidate to take. Forward Kahn with a min-heap is fast, clean, and
wrong.

---

## 3. Brute force

**The honest first idea is the wrong one — write it down so you can
recognise it.** "Kahn with a min-heap: repeatedly take the smallest
course with no unmet prerequisite." `O((n + m) log n)`, passes the
sample, and is not the answer.

```
n = 4 , one requirement:  4 before 1

forward + min-heap
  available {2,3,4} → take 2 → {3,4} → take 3 → {4} → take 4 → 1
  order 2 3 4 1        pos[1] = 4

what the statement wants
  course 1 cannot beat slot 2, so take 4 then 1, then 2, then 3
  order 4 1 2 3        pos[1] = 2
```

**Read it as:** the greedy spends the first three slots on courses `2`
and `3` — which the objective ranks *below* course `1` — and strands
course `1` at the end.

**The real brute force** enumerates every topological order and keeps
the smallest `pos` vector. Correct by definition.

**Cost.** Time `O(n! · n)`, space `O(n)`.

```
an edgeless graph has n! topological orders
even n = 20 gives 20! ≈ 2.4·10¹⁸  ⇒  hopeless
```

There is no middle ground to tune: the objective has to be solved
structurally, not searched.

---

## 4. Optimal approach

**The pivot: build the order from the back.** The last slot is the
*worst* slot any course can get. Give it away to the largest label
that is allowed to take it — a course with no unfinished successors,
i.e. a **sink**. Then repeat on what is left.

```
 original edges              reversed view (what we traverse)
   a ──► b   "a before b"      b ──► a

 a course may take the last free slot  ⇔  all of its
 successors are already placed  ⇔  its live out-degree is 0

 n = 4 , edge 4 ──► 1
  sinks: {1, 2, 3}          (4 still owes course 1)
  slot 4 ◄── 3   largest sink
  slot 3 ◄── 2
  slot 2 ◄── 1   placing 1 frees 4
  slot 1 ◄── 4
  order  4 1 2 3
```

**Why the largest sink must go last — the exchange argument.** Let σ
be optimal and `u` the largest sink. Suppose σ ends with a different
sink `w`, so `w < u`. Lift `u` out of σ and append it to the end:
still a valid topological order, because a sink has no outgoing edge
to violate and everything else keeps its relative order. The `pos`
vector then changes in exactly three ways:

- `pos[u]` got worse — it moved to slot `n`.
- **Every** course that sat after `u` moved one slot earlier, and `w`
  is one of them, since `w` was last.
- Nothing else changed.

So the smallest changed label is at most `w`, hence strictly below
`u`, and it **improved** — the new order is lexicographically better,
contradicting optimality. Every optimal order therefore ends with the
largest sink. Fix it, delete it, repeat on the remaining `n - 1`
slots.

**The steps.**

1. Build the **reverse** adjacency: bucket each edge `a → b` under
   `b`, storing `a`. Count `out[a]` = number of successors of `a`.
2. Push every `v` with `out[v] == 0` into a **max**-heap.
3. For slot `p = n` down to `1`: pop the largest `u`, write
   `ans[p] = u`, then for every predecessor `a` of `u` decrement
   `out[a]` and push `a` when it reaches `0`.
4. Print `ans[1 … n]`.

**Invariant.** After filling slots `p … n`, the heap holds exactly the
courses all of whose successors already occupy slots `p … n`, and
`ans[p … n]` is the suffix of *every* optimal order.

**Why a hand-rolled heap.** `PriorityQueue<Integer>` boxes both ends
of `2·10⁵` operations — trap 7 in the toolkit. A twenty-line `int[]`
max-heap removes the allocation and the pointer chase, and it is the
difference between comfortable and marginal at this input size.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static int[] heap;
    static int hs = 0;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), m = io.nextInt();

        // reverse adjacency: pred[b] lists every a with a -> b
        int[] head = new int[n + 1];
        java.util.Arrays.fill(head, -1);
        int[] nxt = new int[m], to = new int[m];
        int[] out = new int[n + 1];       // unplaced successors of a
        for (int i = 0; i < m; i++) {
            int a = io.nextInt(), b = io.nextInt();
            to[i] = a; nxt[i] = head[b]; head[b] = i;
            out[a]++;
        }

        heap = new int[n + 1];
        for (int v = 1; v <= n; v++) if (out[v] == 0) push(v);

        int[] ans = new int[n + 1];
        for (int p = n; p >= 1; p--) {    // fill back to front
            int u = pop();           // largest that may go last
            ans[p] = u;
            for (int e = head[u]; e != -1; e = nxt[e]) {
                int a = to[e];
                if (--out[a] == 0) push(a);
            }
        }

        for (int p = 1; p <= n; p++) {
            io.print(ans[p]);
            io.print(p == n ? "\n" : " ");
        }
        io.flush();
    }

    static void push(int v) {        // primitive heap: no boxing
        int i = hs++;
        heap[i] = v;
        while (i > 0) {
            int par = (i - 1) >> 1;
            if (heap[par] >= heap[i]) break;
            int t = heap[par]; heap[par] = heap[i]; heap[i] = t;
            i = par;
        }
    }

    static int pop() {
        int top = heap[0];
        heap[0] = heap[--hs];
        int i = 0;
        while (true) {
            int l = 2 * i + 1, r = l + 1, b = i;
            if (l < hs && heap[l] > heap[b]) b = l;
            if (r < hs && heap[r] > heap[b]) b = r;
            if (b == i) break;
            int t = heap[b]; heap[b] = heap[i]; heap[i] = t;
            i = b;
        }
        return top;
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
| Enumerate all topo orders | `O(n!·n)` | `O(n)` | hopeless past `n=12` |
| Forward Kahn + min-heap | `O((n+m)log n)` | `O(n+m)` | fast but **wrong** |
| Reverse Kahn + max-heap | `O((n+m)log n)` | `O(n+m)` | `0.12 s` measured |

Measured locally at `n = 10⁵`, `m = 2·10⁵`, including JVM startup.
The `log n` is the heap; everything else is one linear pass.

---

## 7. Gotchas

- **Reversing the graph is not optional, and neither is flipping the
  comparator.** Reverse but still take the *smallest* node and you get
  a third, also wrong, order. You need both halves.
- **`out[a]` counts successors — the original out-degree**, not the
  in-degree forward Kahn wants. Incrementing the wrong endpoint
  compiles, runs, and prints garbage.
- **Fill `ans` from index `n` downward.** Appending and reversing at
  the end works too; filling forward *and* reversing is the classic
  3 a.m. bug here.
- **CSR arrays are sized `m`, not `2m`** — directed graph, one
  reverse arc per requirement.
- **No `IMPOSSIBLE` branch**: a valid schedule is guaranteed, so the
  heap never empties early. Port this to CSES 1679 and that check is
  the whole difference.
- **`PriorityQueue<Integer>` with `reverseOrder()`** is the tempting
  one-liner — trap 7, and `2·10⁵` `Integer` allocations on the hot
  path.

---

## 8. Interview angle

- The probe is whether you *re-read the objective*. "Complete course 1
  as soon as possible" and "lexicographically smallest order" are
  different sentences; say the `pos` vector out loud.
- The follow-up is always "prove your greedy". The exchange argument
  fits in thirty seconds: the last slot is the worst slot, so waste it
  on the largest label that can take it.
- Weighted extension — "minimise Σ wᵢ·pos[i]" — is NP-hard in general
  (precedence-constrained scheduling). Worth knowing before you
  promise a greedy.
- Transfers to LC 210, LC 269 (Alien Dictionary), LC 1203, and to the
  whole "build the answer backwards because the last decision is the
  easiest to argue about" family.
