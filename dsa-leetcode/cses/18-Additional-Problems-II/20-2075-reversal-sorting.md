# 20. Reversal Sorting

> **CSES 2075** · [Task page](https://cses.fi/problemset/task/2075)
> **Difficulty** ★★★★★ · **Pattern** Implicit treap with lazy reversal
> **LeetCode cousin** Pancake Sorting (969) — same plan, no size limit
> **Harness** FastIO required — `n ≤ 2·10⁵` in, up to `n` lines out

---

## 1. The problem

You are given a permutation of `1 … n`. Sort it by reversing subarrays.
Each move picks positions `a ≤ b` and reverses `x[a … b]` in place. Any
solution using **at most `n` reversals** is accepted.

**Input** — line 1: `n`. Line 2: the `n` values `x_1 … x_n`.

**Output** — line 1: `k`, the number of reversals. Then `k` lines, each
with two integers `a` and `b` (1-indexed, into the array as it stands
at that moment).

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| `x` | a permutation of `1 … n` |
| Reversals allowed | at most `n` |
| Time limit | 1.00 s |

**Example**

```
Input        Output
4            2
2 3 1 4      1 3
             2 3
```

`2 3 1 4` — reverse positions `1…3` → `1 3 2 4`; reverse positions
`2…3` → `1 2 3 4`. Two moves, and `2 ≤ n = 4`.

---

## 2. What is really being asked

**Classify it first: the algorithm is trivial and the data structure is
the whole problem.** That inversion is rare and it is exactly why this
task has a low solve count. Most CSES problems hide a clever algorithm
behind a simple structure; this one hides a heavy structure behind a
three-line algorithm.

**The algorithm, in one sentence.** Selection sort with reversals: for
`i = 1, 2, …`, find where the smallest unplaced value currently sits,
say position `j ≥ i`, and reverse `[i, j]`. That drops the minimum onto
position `i` and never disturbs the finished prefix. It uses at most
`n − 1` reversals, comfortably inside the budget. **The budget is not
the constraint — time is.**

**The real question is therefore: how do you reverse an arbitrary
subarray `2·10⁵` times without touching `2·10⁵` elements each time?**
An array cannot. A linked list cannot either — reversing a range in a
doubly linked list means flipping every internal pointer, still `O(len)`.

**Name the parent technique: a rope.** A balanced BST keyed by
*position* rather than by value, where a node's in-order rank is its
index, and a range is reversed by flipping one lazy bit on the subtree
that spans it. In competitive programming the practical rope is the
**implicit treap**. Everything else in this file is bookkeeping around
that one idea.

---

## 3. Brute force

**The honest first idea.** Keep `x` as an `int[]` plus `pos[v]`, the
index of value `v`. For each `i`, read `j = pos[i]`, reverse the
`int[]` slice with a two-pointer loop, and fix `pos` for every element
you moved.

**Cost.** Time `O(n²)`, space `O(n)`.

```
random permutation ⇒ the minimum of the remaining m elements
sits on average m/2 positions away
Σ over i of (n − i)/2  ≈  n²/4  =  10¹⁰ element moves
Java does ~10⁸ simple ops/s  ⇒  ~100 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** the worst case is not some adversarial permutation — the
*average* permutation already costs quadratic work, so no input-specific
shortcut saves this.

**Why the two obvious repairs fail.**

- *"Use a linked list."* Reversing a range of a doubly linked list is
  still `O(len)`: every `prev`/`next` inside the range flips.
- *"Only mark the reversal and resolve it later."* Marks on overlapping,
  arbitrarily nested ranges do not compose — after a few dozen moves you
  cannot answer "what is at position `p`?" without replaying them all.
  Marks compose **only** when each mark owns a disjoint subtree, which
  is precisely what a balanced BST gives you.

---

## 4. Optimal approach

Store the sequence in a treap: in-order traversal = the array, each node
carries `sz` (subtree size), `mn` (smallest value in the subtree) and a
`rev` bit meaning "my subtree is logically reversed, I have not told my
children yet".

```
 sequence 3 1 4 2        in-order = the array, keys are implicit

              ┌──────────┐
              │ val 4    │ sz 4  mn 1  rev 0
              └─┬──────┬─┘
        ┌───────┘      └───────┐
   ┌────┴────┐            ┌────┴────┐
   │ val 3   │ sz 2       │ val 2   │ sz 1
   │ mn 1    │            │ mn 2    │
   └───┬─────┘            └─────────┘
       └──┐
     ┌────┴────┐
     │ val 1   │ sz 1  mn 1
     └─────────┘

 find the minimum's index: start at the root, acc = 0
   mn(left) = 1 = global min  → go left,  acc stays 0
   mn(left of that) = 1       → go left,  acc stays 0
   node value 1 = min         → index = acc + sz(left) + 1 = 1
```

**Three primitives, all `O(log n)` expected.**

1. `split(t, k)` → two treaps, the first holding the leading `k`
   elements. Descend by comparing `k` against `sz(left)`.
2. `merge(a, b)` → one treap with `a`'s elements before `b`'s. Descend
   by comparing random priorities.
3. `minPos(t)` → the 1-based index of the smallest value, by descending
   toward whichever side holds `mn`.

Every one of them calls `push(t)` before reading `t`'s children: if
`rev[t]` is set, swap the child pointers, flip the child bits, clear
`rev[t]`. That is the whole trick — **the reversal never moves data, it
moves one bit down one level at a time, lazily, only along paths someone
actually walks.**

**One round of the main loop**, with `i` = how many values are already
finalised plus one:

```
 remaining sequence          (occupies absolute positions i … n)
 ┌─────────────┬──────────────────┐
 │  1 … j      │   j+1 … m        │   j = minPos(root)
 └─────────────┴──────────────────┘
       split(root, j) → A , B
 flip rev[A]        A is reversed, so the min is now A's first element
       split(A, 1)  → head , rest      head is the min: drop it
 root = merge(rest, B)
 emit the pair (i, i + j − 1)          absolute, not relative
```

**Why `i + j − 1`.** The judge replays your moves on the full array. The
treap only holds the *unfinished* tail, which starts at absolute
position `i`, so a relative index `j` is absolute index `i + j − 1`.

**Skip `j = 1`.** The minimum is already in place; reversing a
single-element range is legal but wastes a move. Skipping keeps `k` at
most `n − 1`.

**Invariant.** After round `i`, absolute positions `1 … i` hold
`1 … i` in order, and the treap holds exactly the remaining `n − i`
values in their current order.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static int[] lf, rg, sz, pr, vl, mn;
    static boolean[] rv;
    static int seed = 987654321;

    static int rnd() {                  // xorshift32
        seed ^= seed << 13;
        seed ^= seed >>> 17;
        seed ^= seed << 5;
        return seed & 0x7FFFFFFF;
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        lf = new int[n + 1]; rg = new int[n + 1];
        sz = new int[n + 1]; pr = new int[n + 1];
        vl = new int[n + 1]; mn = new int[n + 1];
        rv = new boolean[n + 1];
        mn[0] = Integer.MAX_VALUE;      // empty subtree
        seed ^= (int) System.nanoTime() | 1;

        int root = 0;
        for (int i = 1; i <= n; i++) {
            vl[i] = io.nextInt();
            sz[i] = 1; mn[i] = vl[i]; pr[i] = rnd();
            root = merge(root, i);
        }

        StringBuilder out = new StringBuilder();
        int k = 0;
        for (int i = 1; i <= n; i++) {
            int j = minPos(root);       // 1-based in the tail
            long s = split(root, j);
            int a = (int) (s >>> 32), b = (int) s;
            if (j > 1) {
                rv[a] ^= true;          // min swings to the front
                k++;
                out.append(i).append(' ')
                   .append(i + j - 1).append('\n');
            }
            long t = split(a, 1);       // discard the minimum
            root = merge((int) t, b);
        }
        io.println(k);
        io.print(out);
        io.flush();
    }

    static void push(int t) {
        if (rv[t]) {
            int x = lf[t]; lf[t] = rg[t]; rg[t] = x;
            if (lf[t] != 0) rv[lf[t]] ^= true;
            if (rg[t] != 0) rv[rg[t]] ^= true;
            rv[t] = false;
        }
    }

    static void pull(int t) {
        sz[t] = sz[lf[t]] + sz[rg[t]] + 1;
        int m = vl[t];
        if (mn[lf[t]] < m) m = mn[lf[t]];
        if (mn[rg[t]] < m) m = mn[rg[t]];
        mn[t] = m;
    }

    // first k elements go left; result packed as (L<<32)|R
    static long split(int t, int k) {
        if (t == 0) return 0L;
        push(t);
        if (sz[lf[t]] >= k) {
            long s = split(lf[t], k);
            lf[t] = (int) s;
            pull(t);
            return ((s >>> 32) << 32) | t;
        }
        long s = split(rg[t], k - sz[lf[t]] - 1);
        rg[t] = (int) (s >>> 32);
        pull(t);
        return ((long) t << 32) | (s & 0xFFFFFFFFL);
    }

    static int merge(int a, int b) {
        if (a == 0 || b == 0) return a | b;
        if (pr[a] > pr[b]) {
            push(a);
            rg[a] = merge(rg[a], b);
            pull(a);
            return a;
        }
        push(b);
        lf[b] = merge(a, lf[b]);
        pull(b);
        return b;
    }

    // index of the smallest value, 1-based
    static int minPos(int t) {
        int acc = 0, best = mn[t];
        while (true) {
            push(t);
            if (mn[lf[t]] == best) { t = lf[t]; continue; }
            if (vl[t] == best) return acc + sz[lf[t]] + 1;
            acc += sz[lf[t]] + 1;
            t = rg[t];
        }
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

        void print(Object o)   { sb.append(o); }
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

| Approach | Time | Space | Verdict at `n = 2·10⁵` |
|---|---|---|---|
| Array + `pos[]`, real reversals | `O(n²)` | `O(n)` | `10¹⁰` moves, ~100 s, TLE |
| Doubly linked list | `O(n²)` | `O(n)` | same pointer count, TLE |
| Implicit treap + lazy `rev` | `O(n log n)` | `O(n)` | ~`7·10⁶` steps, ~0.3 s, AC |

---

## 7. Gotchas

- **Never let `rv[0]` become `true`.** Node `0` is the shared null
  sentinel; one stray flip on it silently corrupts every future `push`.
  Guard both children before flipping.
- **`mn[0] = Integer.MAX_VALUE`, `sz[0] = 0`.** Leaving `mn[0]` at its
  default `0` makes `minPos` walk into the null child forever.
- **`push` before every read of `lf`/`rg`** — inside `split`, `merge`
  *and* `minPos`. Missing it in `minPos` is the classic bug: the search
  descends a stale, un-reversed shape and returns a wrong index, so the
  output is a legal-looking but non-sorting move list.
- **Emit absolute positions.** `i + j − 1`, not `j`. The judge applies
  your moves to the whole array, not to the tail you are holding.
- **`k` must be printed before the moves**, so buffer the move lines in
  a separate `StringBuilder` and print the count first.
- **Recursion here is fine.** `split`/`merge` recurse to treap depth,
  `O(log n)` expected ≈ 40 frames — this is not toolkit trap 5, which
  is about `O(n)`-deep DFS. No `1 << 26` stack thread needed.

---

## 8. Interview angle

- **The probe.** "Support reverse(l, r) and get(i) on a sequence of
  `2·10⁵` elements, `2·10⁵` operations." If you answer *"balanced BST
  keyed by implicit index, lazy reversal bit, push on descent"*, you
  have cleared the bar. The selection-sort layer on top is the easy half
  and interviewers know it.
- **The follow-up.** "Now also support insert and delete at position
  `p`." Free — `split`, `merge`, done. That extensibility is the reason
  to reach for a rope instead of hand-rolling a block decomposition.
- **The trap they set.** Many candidates propose sqrt-decomposition with
  per-block reverse flags. It works and is `O(√n)` per op, but the
  block-splitting edge cases are far worse to write under time pressure
  than 40 lines of treap. Say why you rejected it, do not pretend it is
  impossible.
- **Transfers to.** Pancake Sorting (969) is the same selection loop
  with prefix-only reversals; Design Skiplist (1206) probes the same
  balanced-order-statistics muscle.
