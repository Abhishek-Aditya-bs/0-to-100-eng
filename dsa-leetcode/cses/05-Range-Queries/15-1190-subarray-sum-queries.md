# 15. Subarray Sum Queries

> **CSES 1190** · [Task page](https://cses.fi/problemset/task/1190)
> **Difficulty** ★★★★☆ · **Pattern** Segment tree, max-subarray merge
> **LeetCode cousin** Maximum Subarray (LC 53) — this is LC 53's
> divide-and-conquer solution turned into a live data structure
> **Harness** FastIO required

---

## 1. The problem

You have an array of `n` integers. `m` times, someone sets one position
to a new value, and after **each** update you must print the maximum
subarray sum of the whole array. The empty subarray counts, so the
answer is never negative.

**Input.** Line 1: `n` and `m`. Line 2: the `n` starting values. Then
`m` lines, each `k x` meaning "set position `k` to `x`".

**Output.** `m` lines: the maximum subarray sum after each update.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n`, `m` | `1 ≤ n, m ≤ 2·10⁵` |
| `xᵢ`, `x` | `−10⁹ ≤ value ≤ 10⁹` |
| `k` | `1 ≤ k ≤ n` |

Time limit 1.00 s, memory limit 512 MB.

**Example.**

```
Input
5 3
1 2 -3 5 -1
2 6
3 1
2 -2

Output
9
13
6
```

After update 1 the array is `1 6 -3 5 -1` and `1+6−3+5 = 9` wins.
After update 2 it is `1 6 1 5 -1` and the prefix `1+6+1+5 = 13` wins.
After update 3 it is `1 -2 1 5 -1` and the best block is `1+5 = 6`.

---

## 2. What is really being asked

**This is Kadane's algorithm with a delete key.** Kadane answers
"maximum subarray sum" in one `O(n)` left-to-right pass, but that pass
is a *scan*: it has no notion of "recompute after this one cell moved".
Re-running it after every update is the obvious thing, and it is
exactly what the constraints are set up to kill.

**The fix is to make the answer composable.** A scan cannot be patched;
a **merge** can. If I know the answer for the left half and the answer
for the right half, can I get the answer for the whole? Not from two
numbers — but yes from **four** numbers per half. That jump from "one
summary value" to "a small tuple that is closed under concatenation" is
the entire insight, and it is what turns any scan into a segment tree.

**The structure this needs is a plain segment tree, no lazy.** Updates
touch one cell, so only the `log₂ n` nodes on one root-to-leaf path
change. There is no range update, so no lazy propagation, no
difference array, no BIT — a Fenwick tree cannot do this at all,
because max-subarray is not invertible and a BIT's prefix trick
requires a group, not just a monoid.

---

## 3. Brute force

**The honest first answer.** Apply the update to the array, then run
Kadane from scratch, print, repeat.

**Cost.** Time `O(n·m)`, space `O(n)`.

```
n = 2·10⁵ , m = 2·10⁵
n · m = 2·10⁵ × 2·10⁵ = 4·10¹⁰ additions
Java  ≈ 10⁸ simple ops/s  ⇒  ~400 s
```

**Read it as:** one Kadane pass per update is four hundred seconds
against a one-second limit, and Kadane is already optimal *per pass* —
so the pass itself has to go, not its constant factor.

- `n · m` — one full scan per update
- Kadane is `O(n)` and cannot be made sublinear as a standalone scan

**The near-miss to reject out loud.** "Only recompute the part that
changed." It sounds right and it is wrong: a single cell flipping from
`−10⁹` to `+10⁹` can join two previously separate blocks into one
optimal subarray spanning the entire array. The effect of one cell is
global, so there is no local patch — you need a structure that already
knows how to glue neighbouring blocks.

---

## 4. Optimal approach

### The node tuple

Each segment tree node summarises its slice with four `long`s:

```
  sum  total of the slice
  pre  best prefix sum      (≥ 0, empty prefix allowed)
  suf  best suffix sum      (≥ 0, empty suffix allowed)
  bst  best subarray sum    (≥ 0, empty subarray allowed)
```

### The merge, which is the whole problem

```
   left child L                right child R
 ┌──────────────────┐      ┌──────────────────┐
 │ sum pre suf bst  │      │ sum pre suf bst  │
 └────────┬─────────┘      └────────┬─────────┘
          └───────────┬─────────────┘
                      ▼
  sum = L.sum + R.sum
  pre = max( L.pre , L.sum + R.pre )
  suf = max( R.suf , R.sum + L.suf )
  bst = max( L.bst , R.bst , L.suf + R.pre )
                                 └── the crossing block
```

**Read it as:** the best block of the union either lives entirely in
the left child, entirely in the right child, or straddles the seam — in
which case it is the best suffix of the left glued to the best prefix
of the right.

- `pre` of the union is either the left child's prefix, or all of the
  left child plus a prefix of the right
- `suf` is the mirror of that
- every quantity is clamped at `0` by allowing the empty block, which
  is exactly what the statement asks for

**Leaf for value `v`:** `sum = v`, and `pre = suf = bst = max(v, 0)`.

### The tree, laid out as a flat array

Pad the leaf count up to a power of two `sz`, then store the tree in
`long[2·sz]` with no objects at all:

```
 node index:            1                 covers [0,7]
                    ┌───┴───┐
                    2       3             [0,3]  [4,7]
                  ┌─┴─┐   ┌─┴─┐
                  4   5   6   7           [0,1] [2,3] …
                 ┌┴┐ ┌┴┐ ┌┴┐ ┌┴┐
                 8 9 10 11 12 13 14 15    the leaves

 leaf holding a[i]  =  index  sz + i        (sz = 8 here)
 parent(i) = i >> 1      children(i) = 2i, 2i+1
```

**Why the power-of-two padding matters.** The merge is **not
commutative** — `L` and `R` cannot be swapped. In a bottom-up iterative
tree built over an arbitrary `n`, the leaves sit in a *rotated* order
and the root would combine the array in the wrong sequence. Padding to
a power of two puts leaf `sz + i` in true left-to-right order, and the
padded tail is filled with the identity tuple `(0,0,0,0)`, which is a
real identity for this merge.

### Steps

1. Round `sz` up to a power of two, allocate four `long[2·sz]`.
2. Write each `a[i]` into leaf `sz + i`; padded leaves stay all-zero.
3. Build: `for i = sz−1 down to 1: pull(i)`.
4. Update `(k, x)`: write leaf `i = sz + k − 1`, then
   `for i >>= 1; i ≥ 1; i >>= 1: pull(i)` — one root path, `log₂ n`
   merges.
5. Print `bst[1]`.

**Invariant.** After every `pull` chain, each internal node's four
values describe exactly its slice of the current array, so `bst[1]` is
the live answer for the whole array.

**Indexing convention.** The input positions `k` are **1-indexed**; the
array slots and the leaf offsets are **0-indexed** (`leaf = sz + k − 1`
does both conversions at once); the tree node indices are **1-indexed**
with node `0` unused. Three conventions in one file — write the
`sz + k − 1` once and never open-code it again.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static int sz;                    // padded leaf count, power of 2
    static long[] sm, pf, sf, bs;     // tree nodes 1 .. 2*sz-1

    static void setLeaf(int i, long v) {
        sm[i] = v;
        long p = Math.max(v, 0L);     // empty block always allowed
        pf[i] = p; sf[i] = p; bs[i] = p;
    }

    static void pull(int i) {
        int l = i << 1, r = l | 1;
        sm[i] = sm[l] + sm[r];
        pf[i] = Math.max(pf[l], sm[l] + pf[r]);
        sf[i] = Math.max(sf[r], sm[r] + sf[l]);
        bs[i] = Math.max(Math.max(bs[l], bs[r]),
                         sf[l] + pf[r]);   // crossing block
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), m = io.nextInt();
        sz = 1;
        while (sz < n) sz <<= 1;
        sm = new long[2 * sz]; pf = new long[2 * sz];
        sf = new long[2 * sz]; bs = new long[2 * sz];

        for (int i = 0; i < n; i++) setLeaf(sz + i, io.nextInt());
        // leaves sz+n .. 2*sz-1 stay (0,0,0,0) = the identity
        for (int i = sz - 1; i >= 1; i--) pull(i);

        for (int t = 0; t < m; t++) {
            int k = io.nextInt();
            long x = io.nextInt();
            int i = sz + k - 1;       // 1-indexed k -> 0-indexed leaf
            setLeaf(i, x);
            for (i >>= 1; i >= 1; i >>= 1) pull(i);
            io.println(bs[1]);
        }
        io.flush();
    }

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

| Approach | Time | Space | Verdict at n = m = 2·10⁵ |
|---|---|---|---|
| Kadane per update | `O(n·m)` | `O(n)` | ~400 s — TLE |
| Rebuild tree per update | `O(n·m)` | `O(n)` | same wall, no gain |
| Segment tree, point update | `O((n+m) log n)` | `O(n)` | ~7·10⁶ — easy |

Roughly `18` merges per update, each a handful of `long` adds and
`Math.max` calls — the whole run is dominated by reading the input.

---

## 7. Gotchas

- **`long` everywhere, no exceptions.** `2·10⁵ × 10⁹ = 2·10¹⁴`, which
  is `10⁵` times past `int`. `sum`, `pre`, `suf`, `bst` and the merge
  temporaries are all `long`; a single `int` in that chain wraps
  silently and Java does not warn you.
- **The empty subarray is allowed.** Clamp the leaf at `max(v, 0)`. If
  you build the "non-empty" variant instead, an all-negative array
  prints its largest element and every such test fails. Read the
  statement line about empty subarrays twice.
- **Pad to a power of two.** The merge is non-commutative. A bottom-up
  iterative tree sized at a raw `n` rotates the leaves and silently
  computes the answer for a rotated array — it passes small samples
  and fails big tests. Either pad, or use a recursive tree.
- **`sz + k − 1`, not `sz + k`.** Input positions are 1-indexed, leaves
  are 0-indexed. Off by one here shifts every update one cell right and
  still produces plausible-looking output.
- **`n = 1` is a real edge case.** Then `sz = 1`, the build loop does
  not run, and node `1` *is* the leaf. The code above handles it; a
  version that assumes `sz ≥ 2` will index node `0`.
- **Do not reach for a BIT.** Max-subarray has no inverse, so the
  Fenwick prefix-subtraction trick does not apply. Segment tree or
  nothing.

---

## 8. Interview angle

- **The probe is "turn a scan into a monoid."** Interviewers love this
  because Kadane is universally known and the follow-up "now support
  updates" separates people who memorised Kadane from people who
  understand why it works. Say the four-field tuple out loud before
  writing any code.
- **The expected follow-up is range queries.** "Max subarray sum inside
  `[a,b]`?" — that is CSES 3226, the next file, and the answer is the
  same node tuple with a range-merge query instead of reading the root.
- **The follow-up after that is lazy propagation.** "Now add `v` to a
  whole range." That breaks this node: `pre` and `suf` are not affine
  in a range-add, so you need a different tuple or a different
  structure. Knowing *why* lazy does not simply drop in is the answer.
- **Transfers to LC 53 and LC 918.** Maximum Subarray, and Maximum Sum
  Circular Subarray — the circular one is the same tuple plus a
  wrap-around case, which is a natural whiteboard extension.
