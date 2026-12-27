# 22. Range Updates and Sums

> **CSES 1735** · [Task page](https://cses.fi/problemset/task/1735)
> **Difficulty** ★★★★☆ · **Pattern** Lazy segment tree, two tags
> **LeetCode cousin** Range Module (LC 715) / My Calendar III
> (LC 732) — both are lazy interval trees with one tag
> **Harness** FastIO required

---

## 1. The problem

Maintain an array of `n` values under three operations: add `x` to
every element of `[a,b]`, set every element of `[a,b]` to `x`, and
report the sum of `[a,b]`.

**Input.** First line: `n` and `q`. Second line: the `n` initial
values. Then `q` lines, each `1 a b x` (add), `2 a b x` (assign), or
`3 a b` (sum).

**Output.** One line per sum query.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n`, `q` | `1 ≤ n, q ≤ 2·10⁵` |
| Values `tᵢ`, `x` | `1 ≤ tᵢ, x ≤ 10⁶` |
| Range | `1 ≤ a ≤ b ≤ n` |
| Time / memory | 1.00 s / 512 MB |

**Example.**

```
Input
6 5
2 3 1 1 5 3
3 3 5
1 2 4 2
3 3 5
2 2 4 5
3 3 5

Output
7
11
15
```

`1+1+5 = 7`. After `+2` on `[2,4]` the array is `2 5 3 3 5 3`, so
`3+3+5 = 11`. After assigning `5` to `[2,4]` it is `2 5 5 5 5 3`, so
`5+5+5 = 15`.

---

## 2. What is really being asked

**This is the canonical lazy-propagation problem, and it is on the
list precisely because of the second tag.** One tag — range add, or
range assign, but not both — is textbook. Two tags force you to
answer "what happens when an add and an assign are both parked on the
same node?", which is where most implementations quietly break.

**Every cheaper structure fails on the update side.** A prefix-sum
array answers sums in `O(1)` and needs `O(n)` to rebuild after any
update. A Fenwick tree handles point-update + prefix-sum, and with
the difference trick it handles range-add + range-sum — but it has no
way to express *assign*, because assignment is not an increment and
does not commute with the increments already sitting in the tree.

**The operations do not commute, so order is part of the state.** An
assign followed by an add is "set to `x`, then add `y`" = value
`x + y`. An add followed by an assign is just `x`. A single `long`
tag per node cannot record which happened; you need the pair, with a
fixed convention for how to read it.

**The convention that makes it work.** Store `(set, add)` on each
node and always interpret it as *assign first, then add*. Every new
operation is folded into that normal form, so a node never carries
more than two numbers no matter how many updates land on it.

---

## 3. Brute force

**The honest first idea.** Keep the array. An add or assign walks
`[a,b]` and writes each cell; a sum walks `[a,b]` and accumulates.
Correct in six lines, and the right thing to say first.

**Cost.** Time `O(q · n)`, space `O(n)`.

```
q · n = 2·10⁵ × 2·10⁵ = 4 × 10¹⁰ cell touches
Java ≈ 10⁸ simple ops/s  ⇒  ~400 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** a single operation on the whole array costs `2·10⁵`
writes, and you are handed `2·10⁵` operations. The budget table in
the toolkit allows `O(n log n)` at this `n`; anything per-element is
three orders of magnitude out.

- a prefix-sum array is the mirrored failure: `O(1)` sums, `O(n)`
  rebuild on every one of the `2·10⁵` updates — same `4·10¹⁰`

---

## 4. Optimal approach

**Step 1 — the segment tree over the sample array.** Node `1` is the
root; node `v` has children `2v` and `2v+1` and stores the sum of its
segment. Leaves are the array cells, 1-indexed.

```
array (1-indexed):  2  3  1  1  5  3

                   v=1 [1..6] 15
                  /              \
         v=2 [1..3] 6        v=3 [4..6] 9
          /        \          /         \
  v=4 [1..2] 5  v=5 [3] 1  v=6 [4..5] 6  v=7 [6] 3
    /      \                 /      \
 v=8 [1] 2 v=9 [2] 3    v=12 [4] 1 v=13 [5] 5
```

**Step 2 — the canonical decomposition.** Any range `[a,b]` is the
disjoint union of at most `2·log₂ n` nodes. A range update stops at
those nodes, parks a tag, and leaves the subtrees below stale:

```
add +2 to [2..4]

                  [1..6] 15 → 21
                 /              \
         [1..3] 6 → 10      [4..6] 9 → 11
         /        \           /        \
    [1..2] 5 → 7  [3]★1→3  [4..5] 6→8  [6] 3
     /      \                /      \
   [1] 2  [2]★3→5        [4]★1→3   [5] 5

★ = canonical cover node. Its own sum is corrected now; its
    children are left wrong until someone pushes the tag down.
```

**Read it as:** three nodes absorb the whole update, and every
ancestor's sum is repaired on the way back up, so the tree is correct
*as seen from the root* at all times.

- `2·log₂ n` — at most two partially covered nodes per level
- "stale" is safe because no read ever reaches a stale node without
  first walking through the tag that explains it

**Step 3 — the tag algebra, which is the whole problem.** Read every
node's tag pair as *assign first, then add*:

```
node tag      incoming op      new tag
(set s, +a)   add x        →   (set s, +(a+x))
(none,  +a)   add x        →   (none,  +(a+x))
(anything)    assign y     →   (set y, +0)
```

**Read it as:** an add folds into whatever is already parked; an
assign is a reset that wipes any pending add, because everything
before an assignment is irrelevant.

- `s` — the pending assign value, or a sentinel meaning "none"
- `a` — the pending increment, applied after the assign
- when `s` is present, `add x` bumps `s` itself: "set to `s`, then
  add `x`" is the same as "set to `s + x`"

**Step 4 — applying a tag to a node is `O(1)` because you know the
length.** Assigning `x` to a segment of `len` cells makes its sum
`x·len`; adding `x` makes it `sum + x·len`. That is the only reason
sums can be maintained without touching the leaves.

**Step 5 — push before you split.** Whenever a recursive call is
about to descend into both children, first apply this node's tag to
both children and clear it. Assign is pushed before add, matching the
convention.

**Invariant.** For every node `v`, `sum[v]` is the true sum of its
segment, and the tags on the path from the root to any node describe
exactly the updates that its subtree has not yet seen.

---

## 5. Java solution

Indexing note: **the array is 1-indexed** (`1 … n`, matching the
input) and **the tree is 1-indexed** (root `1`, children `2v`,
`2v+1`). Arrays are sized `4n` so the implicit tree always fits, even
when `n` is not a power of two. Recursion depth is `⌈log₂ n⌉ ≈ 18` —
toolkit trap 5 does *not* apply here, no big-stack thread needed.

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    static final long NONE = Long.MIN_VALUE;  // no pending assign
    static long[] sum, lzSet, lzAdd;

    static void build(int v, int l, int r, int[] a) {
        if (l == r) { sum[v] = a[l]; return; }
        int m = (l + r) >>> 1;
        build(2 * v, l, m, a);
        build(2 * v + 1, m + 1, r, a);
        sum[v] = sum[2 * v] + sum[2 * v + 1];
    }

    static void putSet(int v, int len, long x) {
        sum[v] = x * len;
        lzSet[v] = x;
        lzAdd[v] = 0;              // assign wipes a pending add
    }

    static void putAdd(int v, int len, long x) {
        sum[v] += x * len;
        if (lzSet[v] != NONE) lzSet[v] += x;   // fold into assign
        else lzAdd[v] += x;
    }

    static void push(int v, int l, int r) {
        int m = (l + r) >>> 1;
        int lenL = m - l + 1, lenR = r - m;
        if (lzSet[v] != NONE) {
            putSet(2 * v, lenL, lzSet[v]);
            putSet(2 * v + 1, lenR, lzSet[v]);
            lzSet[v] = NONE;
        }
        if (lzAdd[v] != 0) {
            putAdd(2 * v, lenL, lzAdd[v]);
            putAdd(2 * v + 1, lenR, lzAdd[v]);
            lzAdd[v] = 0;
        }
    }

    // type 1 = add x, type 2 = assign x
    static void update(int v, int l, int r, int ql, int qr,
                       long x, int type) {
        if (qr < l || r < ql) return;
        if (ql <= l && r <= qr) {
            if (type == 1) putAdd(v, r - l + 1, x);
            else putSet(v, r - l + 1, x);
            return;
        }
        push(v, l, r);
        int m = (l + r) >>> 1;
        update(2 * v, l, m, ql, qr, x, type);
        update(2 * v + 1, m + 1, r, ql, qr, x, type);
        sum[v] = sum[2 * v] + sum[2 * v + 1];
    }

    static long query(int v, int l, int r, int ql, int qr) {
        if (qr < l || r < ql) return 0;
        if (ql <= l && r <= qr) return sum[v];
        push(v, l, r);
        int m = (l + r) >>> 1;
        return query(2 * v, l, m, ql, qr)
             + query(2 * v + 1, m + 1, r, ql, qr);
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), q = io.nextInt();
        int[] a = new int[n + 1];
        for (int i = 1; i <= n; i++) a[i] = io.nextInt();

        sum = new long[4 * n];
        lzSet = new long[4 * n];
        lzAdd = new long[4 * n];
        Arrays.fill(lzSet, NONE);
        build(1, 1, n, a);

        for (int t = 0; t < q; t++) {
            int type = io.nextInt();
            int l = io.nextInt(), r = io.nextInt();
            if (type == 3) io.println(query(1, 1, n, l, r));
            else update(1, 1, n, l, r, io.nextLong(), type);
        }
        io.flush();
    }

    // ---------- reusable harness ----------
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

        int nextInt() throws IOException { return (int) nextLong(); }

        long nextLong() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            boolean neg = c == '-';
            if (neg) c = read();
            long x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return neg ? -x : x;
        }

        void println(Object o) { sb.append(o).append('\n'); }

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
| Rewrite the array | `O(q·n)` | `O(n)` | ~400 s → TLE |
| Fenwick + diff trick | `O(q log n)` | `O(n)` | no assign → WA |
| Lazy segment tree | `O((n+q) log n)` | `O(n)` | ~0.4 s → AC |

`q log n = 2·10⁵ × 18 ≈ 3.6·10⁶` node visits, each a handful of
`long[]` reads. Memory is `3 × 4n` longs ≈ **19 MB**.

---

## 7. Gotchas

- **Every accumulator is a `long`.** Values start at `10⁶` but `q`
  adds of `10⁶` push a single cell to `2·10¹¹`, and `n` of those sum
  to `4·10¹⁶`. Toolkit trap 3, at its most brutal — `int` here is a
  wrong answer, not a crash.
- **`0` is a legal assign value only via arithmetic, so pick a real
  sentinel.** The statement guarantees `x ≥ 1`, but using `0` as "no
  pending assign" is still a habit that breaks the moment a variant
  allows `x = 0`. `Long.MIN_VALUE` costs nothing.
- **`putSet` must zero `lzAdd`.** Forgetting it re-applies an
  increment that the assignment already invalidated. The sample does
  not catch this — the assign there happens after the sum query.
- **Push assign before add.** The pair means "assign, then add". If
  `push` fires the add first, a node holding both tags produces
  `x` instead of `x + a`.
- **Size the arrays `4n`, not `2n`.** For `n = 6` the implicit tree
  reaches index `13`; `2n = 12` throws. The `4n` bound is the safe
  one for any `n`.
- **`build` on a 1-indexed `a`.** Reading into `a[0…n-1]` while
  building over `[1,n]` reads `a[n]` out of bounds or silently
  shifts every value by one.

---

## 8. Interview angle

- **What is probed:** can you compose two lazy tags correctly? The
  interviewer will ask you to state the normal form ("assign then
  add") before you write a line — that is the real answer, and the
  code is bookkeeping around it.
- **The follow-up:** "now add a range-multiply." The same trick
  scales: the normal form becomes `value → value·m + a`, one affine
  map per node, and composing two affine maps is one line. Say
  "affine" and you have answered it.
- **Second follow-up:** "why not a Fenwick tree?" Because Fenwick
  encodes an abelian group of increments; assignment is idempotent
  and not invertible, so it has no difference-array representation.
- **Transfers to:** LC 715 (Range Module), LC 732 (My Calendar III),
  LC 2569 (Handling Sum Queries After Update) — all lazy trees, all
  decided by getting the tag composition right.
