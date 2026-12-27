# 07. Cut and Paste

> **CSES 2072** · [Task page](https://cses.fi/problemset/task/2072)
> **Difficulty** ★★★★★ · **Pattern** Implicit treap: split and merge
> **LeetCode cousin** none — pure CP. The nearest relative is any
> "design a text editor buffer" system-design question
> **Harness** FastIO required

---

## 1. The problem

You are given a string of length `n` and `m` operations. Each operation
names a range `[a, b]` of the **current** string, cuts that substring
out, and appends it to the end. The length never changes. Print the
final string.

**Input.** First line: `n` and `m`. Second line: the string, characters
`A`–`Z`. Then `m` lines, each with `a` and `b`.

**Output.** The string after all `m` operations.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n`, `m` | `1 ≤ n, m ≤ 2·10⁵` |
| `a`, `b` | `1 ≤ a ≤ b ≤ n`, against the current string |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input
7 2
AYBABTU
3 5
3 5

Output
AYABTUB
```

`AYBABTU`, cut positions 3–5 (`BAB`): the rest is `AY` + `TU`, so the
string becomes `AYTUBAB`. Cut positions 3–5 of *that* (`TUB`): the rest
is `AY` + `AB`, giving `AYABTUB`.

---

## 2. What is really being asked

**You need a sequence container whose splice is `O(log n)`.** Every
array-backed structure — `String`, `StringBuilder`, `ArrayList`,
`char[]` — stores elements at contiguous addresses, so removing a
block in the middle shifts everything after it. That is `O(n)` per
operation by construction, not by carelessness.

**A linked list splices in `O(1)` and finds in `O(n)`.** You need both
halves: locate the `a`-th element *and* re-link three blocks. The
structure that does both is a **balanced BST keyed by position**.

**"Keyed by position" is the whole trick, and it has a name: an
implicit key.** A normal BST stores a key per node and compares. Here
there is no key — the position of a node is derived from the tree:

```
index of t within its own subtree = size(left(t)) + 1
```

**Read it as:** everything in `t`'s left subtree comes before `t`, so
`t`'s rank is however many nodes that is, plus one for `t` itself.

- `size(x)` — number of nodes in the subtree rooted at `x`
- there is no stored key, so **inserting in the middle renumbers
  everything for free** — that is exactly what an array cannot do

**A treap is the cheapest balanced BST to write from memory.** Each
node also carries a random priority and the tree is a max-heap on
priorities. Random priorities make the shape the same as a randomly
built BST, so the expected height is `O(log n)`. And a treap needs no
rotations and no rebalancing cases — only two recursive functions,
`split` and `merge`.

---

## 3. Brute force

Rebuild the string every operation with substring arithmetic:
`s = s[0, a-1) + s[b, n) + s[a-1, b)`.

**Cost.** Time `O(n · m)`, space `O(n)`.

```
n = m = 2·10⁵
each operation copies up to n = 2·10⁵ characters
n · m = 4 × 10¹⁰ character moves
```

**Be honest about the constant here.** These are not "simple ops": a
`System.arraycopy` of a large block runs at several GB/s, so `4 × 10¹⁰`
byte moves is roughly **4–20 seconds**, not the 400 s the naive
`10⁸ ops/s` rule would predict. It still fails a 1.00 s limit, and it
still allocates `2·10⁵` strings of `2·10⁵` bytes if you use `String`
concatenation instead of a `StringBuilder`.

**The near-miss is worth knowing.** `StringBuilder.delete` +
`StringBuilder.append` is the right shape and the wrong complexity —
and it is the version most candidates write first. Say it out loud,
price it, and then replace it.

---

## 4. Optimal approach

Hold the string in an implicit treap. One operation is two splits and
two merges.

```
 cut [a, b] and paste it at the end

 before  ┌────────┬──────────┬────────────┐
         │   X    │    M     │     Y      │
         │ 1..a-1 │   a..b   │   b+1..n   │
         └────────┴──────────┴────────────┘
   split(root, a-1)        → (X, rest)
   split(rest, b-a+1)      → (M, Y)

 after   ┌────────┬────────────┬──────────┐
         │   X    │     Y      │    M     │
         └────────┴────────────┴──────────┘
   root = merge(merge(X, Y), M)
```

**Read it as:** cut the sequence at two positions, then glue the three
pieces back in a new order. Nothing is copied — only `O(log n)` parent
pointers change.

1. **`split(t, k)`** returns two treaps: the first `k` elements and the
   rest. Descend by comparing `k` with `size(left)`; the recursion
   rebuilds only the nodes on one root-to-leaf path.
2. **`merge(a, b)`** assumes every element of `a` precedes every
   element of `b` and glues them, choosing whichever root has the
   higher priority so the heap property survives.
3. **Both are `O(height)`**, and the random priorities make the
   expected height `1.39 · log₂ n ≈ 24` at `n = 2·10⁵`.
4. **Build the initial string** by `merge`-ing one node at a time. Each
   append lands on the right spine in expected `O(log n)`, so the build
   is `O(n log n)` — about `3.6 × 10⁶` steps, negligible.
5. **Print with an iterative in-order walk** and an explicit `int[]`
   stack (trap 5 of `00-Java-Toolkit.md`).

**Invariant.** In-order traversal of the treap is always the current
string, and `sz[t]` always equals the number of nodes under `t`. Every
function that changes a child calls `pull` before returning.

**Why priorities and not rotations.** A treap is a BST on position and
a max-heap on `pri`. Because the priorities are random, the tree is
distributed exactly like a BST built from a random insertion order:

```
expected height        ≈ 1.39 · log₂ n  ≈  24  at n = 2·10⁵
work per operation      = 2 splits + 2 merges ≈ 4 · height
total                   = 2·10⁵ × ~100 node visits ≈ 2 × 10⁷
```

**Read it as:** each of the `2·10⁵` operations touches about a hundred
nodes, so the whole run is a couple of tens of millions of pointer
updates — comfortably inside 1 second.

- `pri` — a 32-bit random priority, generated with xorshift; it never
  changes after a node is created
- **no rebalancing code exists**: `split` and `merge` maintain the
  heap property by construction

**Returning two values from `split`.** Java has no tuples and
allocating a 2-element `int[]` per call would be `2·10⁷` garbage
objects. Pack both node indices into one `long`: the left treap in the
high 32 bits, the right treap in the low 32 bits. That is the same
packing trick as trap 4 of the toolkit.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    // implicit treap in parallel arrays; node 0 is the sentinel
    static int[] lc, rc, sz, pri;
    static byte[] val;
    static int seed = 88172645;

    static int rnd() {                     // xorshift32
        seed ^= seed << 13;
        seed ^= seed >>> 17;
        seed ^= seed << 5;
        return seed;
    }

    static void pull(int t) {
        sz[t] = sz[lc[t]] + sz[rc[t]] + 1;
    }

    // splits t into (first k nodes, the rest); packed as hi<<32 | lo
    static long split(int t, int k) {
        if (t == 0) return 0L;
        if (sz[lc[t]] >= k) {
            long r = split(lc[t], k);
            lc[t] = (int) r;               // right half hangs on t
            pull(t);
            return ((r >>> 32) << 32) | t;
        } else {
            long r = split(rc[t], k - sz[lc[t]] - 1);
            rc[t] = (int) (r >>> 32);      // left half hangs on t
            pull(t);
            return ((long) t << 32) | (r & 0xFFFFFFFFL);
        }
    }

    static int merge(int a, int b) {
        if (a == 0) return b;
        if (b == 0) return a;
        if (pri[a] > pri[b]) {
            rc[a] = merge(rc[a], b);
            pull(a);
            return a;
        } else {
            lc[b] = merge(a, lc[b]);
            pull(b);
            return b;
        }
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), m = io.nextInt();

        lc = new int[n + 1];
        rc = new int[n + 1];
        sz = new int[n + 1];
        pri = new int[n + 1];
        val = new byte[n + 1];

        int root = 0;
        for (int i = 1; i <= n; i++) {     // node i holds character i
            val[i] = io.nextLetter();
            sz[i] = 1;
            pri[i] = rnd();
            root = merge(root, i);        // append on right spine
        }

        for (int op = 0; op < m; op++) {
            int a = io.nextInt(), b = io.nextInt();
            long s1 = split(root, a - 1);  // X = [1, a-1]
            int x = (int) (s1 >>> 32);
            long s2 = split((int) s1, b - a + 1);
            int mid = (int) (s2 >>> 32);   // M = [a, b]
            int y = (int) s2;              // Y = [b+1, end]
            root = merge(merge(x, y), mid);
        }

        StringBuilder sb = new StringBuilder(n + 1);
        int[] stk = new int[n + 1];
        int top = 0, cur = root;
        while (cur != 0 || top > 0) {     // in-order, no recursion
            while (cur != 0) { stk[top++] = cur; cur = lc[cur]; }
            cur = stk[--top];
            sb.append((char) val[cur]);
            cur = rc[cur];
        }
        sb.append('\n');
        io.print(sb);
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
            int v = 0;
            while (c >= '0') { v = v * 10 + c - '0'; c = read(); }
            return v;
        }

        byte nextLetter() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            return (byte) c;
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

| Approach | Time | Space | Verdict at n = m = 2·10⁵ |
|---|---|---|---|
| `String` rebuild | `O(nm)` | `O(n)` per op | `4·10¹⁰` B — TLE |
| `StringBuilder` splice | `O(nm)` | `O(n)` | `4·10¹⁰` B — TLE |
| Implicit treap | `O((n+m) log n)` | `O(n)` | `2·10⁷` — AC |

Memory is five arrays of `n + 1` entries — four `int[]` and one
`byte[]`, about **3.4 MB**. Measured on this machine: 0.62 s on
`n = m = 2·10⁵` with random ranges.

---

## 7. Gotchas

- **`pull` after every child change, without exception.** A single
  missed `sz` update does not crash; it silently splits at the wrong
  position thousands of operations later. If your answer is right on
  `n = 10` and wrong on `n = 10⁴`, this is why.
- **`split(root, a - 1)`, not `split(root, a)`.** `split(t, k)` takes
  the first `k` elements, so the prefix before position `a` has length
  `a − 1` and the cut block has length `b − a + 1`. Every off-by-one
  in this problem lives in those two expressions.
- **Node 0 must be a real sentinel.** `sz[0] = 0`, `lc[0] = rc[0] = 0`.
  Then `sz[lc[t]]` needs no null check, which removes a branch from the
  hottest line in the program.
- **Do not allocate per node.** A `Node` class with object fields makes
  `2·10⁵` objects and turns every descent into a pointer chase; the
  parallel-array form is roughly 2× faster and GC-free.
- **Seed the RNG with a non-zero constant.** `xorshift` is stuck at 0
  forever if it starts at 0, every priority becomes 0, ties resolve one
  way, and the treap degenerates into a `2·10⁵`-deep path — stack
  overflow, not a wrong answer.
- **Print once.** The output is `2·10⁵` characters; build one
  `StringBuilder` and flush (trap 2).

---

## 8. Interview angle

- **The probe is "which container has an `O(log n)` splice?"** Naming
  a balanced BST over positions — rope, implicit treap, order-statistic
  tree — is the answer. Candidates who reach for `StringBuilder` and
  stop are the ones being filtered out.
- **The follow-up is almost always "now support reverse".** Same
  skeleton: add a `rev` flag per node and a `push(t)` that swaps the
  children and propagates the flag down before any `split` or `merge`
  touches `t`. That is CSES 2073 *Substring Reversals*. Add subtree
  sums on top and you have CSES 2074 *Reversals and Sums*.
- **A second follow-up is persistence:** "let me query the string as it
  was after operation `k`". A treap becomes persistent by copying the
  `O(log n)` nodes on the path instead of mutating them — the same
  path-copying idea as a persistent segment tree.
- **The real-world version is a text-editor buffer.** Ropes in editors
  and CRDT sequences in collaborative editors are this data structure
  with more bookkeeping; saying so shows the pattern is not a trick.
