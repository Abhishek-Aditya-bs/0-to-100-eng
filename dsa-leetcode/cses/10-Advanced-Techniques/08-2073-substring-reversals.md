# 08. Substring Reversals

> **CSES 2073** · [Task page](https://cses.fi/problemset/task/2073)
> **Difficulty** ★★★★★ · **Pattern** Implicit treap, lazy reversal
> **LeetCode cousin** none — pure CP (LC 1206 Design Skiplist is nearest)
> **Harness** FastIO required — 2·10⁵ ops plus a 2·10⁵-char string

## 1. The problem

A string of length `n` over `A–Z`, positions numbered `1 … n`. Process
`m` operations; each gives `a`, `b` and reverses the substring from
position `a` to position `b` **in place**. Print the final string after
all `m` operations — nothing is printed in between.

**Input.** Line 1: `n`, `m`. Line 2: the string. Then `m` lines `a b`.

**Output.** One line: the final string.

| Quantity | Range |
|---|---|
| `n` (string length) | `1 ≤ n ≤ 2·10⁵` |
| `m` (operations) | `1 ≤ m ≤ 2·10⁵` |
| `a`, `b` | `1 ≤ a ≤ b ≤ n` |

Time limit 1.00 s, memory 512 MB.

**Example**

```
Input:
7 2
AYBABTU
3 4
4 7

Output:
AYAUTBB
```

`AYBABTU` → reverse 3–4 (`BA` → `AB`) → `AYABBTU` → reverse 4–7
(`BBTU` → `UTBB`) → `AYAUTBB`.

## 2. What is really being asked

**Strip the string away: this is a container question.** Build a
sequence in which "cut out `a … b` and reverse it" costs `O(log n)`, not
`O(b − a)`. An array cannot — reversing genuinely touches every cell —
so the character must stop living at a fixed address.

**The object is a balanced BST keyed by position, not by value** — an
**implicit treap**, a rope. It holds the characters in in-order; a
node's key is *how many nodes precede it*, read off subtree sizes
rather than stored. Nothing knows its own index, so re-shaping the tree
relabels every index for free.

**Reversal is lazy because it is structurally cheap.** Reversing a
subtree's in-order sequence is exactly "swap the two children of every
node in it". You never run that sweep: flip one boolean at the root of
the piece and let it trickle down only where someone walks.

## 3. Brute force

**The honest first idea.** Keep a `char[]` and run the two-pointer
reverse you would write in any interview: `i = a-1`, `j = b-1`, swap
and close in. Obviously correct, and what you say first.

**Cost.** Time `O(n·m)`, space `O(n)`.

```
worst case per op = n/2 = 10⁵ swaps
total             = 2·10⁵ × 10⁵ = 2 × 10¹⁰ swaps
Java ≈ 10⁸ simple ops/s  ⇒  ~200 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** an adversary sends `m` copies of `1 n` and the array
solution goes quadratic. No constant factor rescues `2·10¹⁰`.

**And no prefix trick exists.** Reversals do not commute, and after two
overlapping ones the permutation is already arbitrary. You must
actually represent the sequence.

## 4. Optimal approach

**Step 1 — the treap in one picture.** Each node holds a character, a
random priority (min-heap upward) and its subtree size. In-order spells
the string; random priorities make it a random BST, expected depth
`≈ 3 log₂ n ≈ 52` at `n = 2·10⁵`.

```
            (B, prio 4, sz 7)
           /                 \
     (Y, 7, sz 3)         (A, 9, sz 3)
      /       \            /       \
  (A,12)   (B,30)      (T,15)   (U,20)

  in-order → A Y B B A T U    positions 1..7 are IMPLICIT
  pos(node) = 1 + |left subtree| + |everything left of it|
```

**Step 2 — `split` and `merge` are the only primitives.**
`split(t, k)` cuts off the first `k` elements; `merge(a, b)` glues two
treaps where all of `a` precedes all of `b`. Each walks one
root-to-leaf path: `O(log n)`.

```
root = [1..n]

split(root, b)   →  L = [1..b]     R = [b+1..n]
split(L,  a-1)   →  A = [1..a-1]   M = [a..b]   ← the piece
                                   ▲
flip rev[M], then merge(merge(A, M), R)  →  [1..n] again
```

**Step 3 — the lazy flag.** `rev[t]` means "this subtree is stored
backwards; nobody below has been told". Before touching `t`'s children
you call `push(t)`:

```
push(t):  if rev[t] —
            swap lc[t] and rc[t]
            flip rev[lc[t]], rev[rc[t]]
            clear rev[t]
```

**Read it as:** reversing a sequence equals mirroring the tree, and
mirroring is one child swap per node — so you perform exactly the swaps
a traversal actually needs. Two flips cancel, hence `^=`, not `=`.

- `lc[t]`, `rc[t]` — child slots of node `t`, `0` is the null sentinel
- `sz[t]` — subtree node count, refreshed by `pull(t)`; a flip never
  changes a size, which is why `split` stays valid

**Step 4 — why `push` comes first everywhere.** `split` steers by
`sz[lc[t]]`, and a pending flip parks the real left subtree on the
right, so descending without pushing reads the mirror image. Every
descent in the code below opens with `push`.

**Step 5 — cost.** Build is `2·10⁵` merges × ~18 steps = `3.6·10⁶`;
each op is 2 splits + 2 merges ≈ 72 steps, so `m` ops = `1.4·10⁷`.
Measured on a random `n = m = 2·10⁵` test: **~0.44 s** with JVM start.

**Invariant.** At every moment, the in-order traversal of the treap
with all pending `rev` flags pushed is exactly the current string, and
`sz[t]` is correct regardless of any pending flag.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Random;

public class Main {

    static int[] lc, rc, sz, pr;
    static char[] val;
    static boolean[] rev;
    static int cnt = 0;

    static int node(char c, int p) {
        int t = ++cnt;
        val[t] = c; pr[t] = p; sz[t] = 1;
        return t;
    }

    // apply a pending reversal to t, hand it to the children
    static void push(int t) {
        if (!rev[t]) return;
        rev[t] = false;
        int x = lc[t]; lc[t] = rc[t]; rc[t] = x;
        if (lc[t] != 0) rev[lc[t]] ^= true;
        if (rc[t] != 0) rev[rc[t]] ^= true;
    }

    static void pull(int t) { sz[t] = 1 + sz[lc[t]] + sz[rc[t]]; }

    // first k nodes go left; result packed as (L << 32) | R
    static long split(int t, int k) {
        if (t == 0) return 0L;
        push(t);
        if (sz[lc[t]] >= k) {
            long s = split(lc[t], k);
            lc[t] = (int) s;
            pull(t);
            return (s >>> 32) << 32 | t;
        }
        long s = split(rc[t], k - sz[lc[t]] - 1);
        rc[t] = (int) (s >>> 32);
        pull(t);
        return (long) t << 32 | (s & 0xFFFFFFFFL);
    }

    static int merge(int a, int b) {
        if (a == 0) return b;
        if (b == 0) return a;
        if (pr[a] < pr[b]) {          // min-heap on priority
            push(a);
            rc[a] = merge(rc[a], b);
            pull(a);
            return a;
        }
        push(b);
        lc[b] = merge(a, lc[b]);
        pull(b);
        return b;
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt(), m = io.nextInt();
        String s = io.next();

        lc = new int[n + 1]; rc = new int[n + 1];
        sz = new int[n + 1]; pr = new int[n + 1];
        val = new char[n + 1]; rev = new boolean[n + 1];

        Random rnd = new Random(12345);
        int root = 0;
        for (int i = 0; i < n; i++)
            root = merge(root, node(s.charAt(i), rnd.nextInt()));

        for (int q = 0; q < m; q++) {
            int a = io.nextInt(), b = io.nextInt();
            long s1 = split(root, b);           // [1..b] | [b+1..n]
            int r = (int) s1;
            long s2 = split((int) (s1 >>> 32), a - 1);
            int mid = (int) s2;                 // [a..b]
            rev[mid] ^= true;
            root = merge(merge((int) (s2 >>> 32), mid), r);
        }

        StringBuilder sb = new StringBuilder(n + 1);
        int[] st = new int[n + 2];
        int top = 0, cur = root;
        while (top > 0 || cur != 0) {           // iterative in-order
            while (cur != 0) {
                push(cur);
                st[top++] = cur;
                cur = lc[cur];
            }
            cur = st[--top];
            sb.append(val[cur]);
            cur = rc[cur];
        }
        io.println(sb);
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

        int nextInt() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            int x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return x;
        }

        String next() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            StringBuilder t = new StringBuilder();
            while (c > ' ') { t.append((char) c); c = read(); }
            return t.toString();
        }

        void println(Object o) { sb.append(o).append('\n'); }

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

## 6. Complexity

| Approach | Time | Space | Verdict at max n, m |
|---|---|---|---|
| `char[]` two-pointer reverse | `O(n·m)` | `O(n)` | `2·10¹⁰` — TLE |
| Implicit treap + lazy flag | `O((n+m) log n)` | `O(n)` | `1.4·10⁷`, 0.44 s |

## 7. Gotchas

- **`push` before every descent, including the output walk.** Forget it
  there and you print a pre-flip mirror image — a bug that survives the
  7-character sample. Test two nested reversals.
- **Flip with `^=`, never `=`.** Reversing a range twice is a no-op;
  assigning `true` silently turns the second reversal into nothing.
- **Never flip `rev[0]`.** `push` guards the children, and `mid` itself
  is never `0` because `a ≤ b` keeps the middle piece non-empty.
- **Do not store an index in a node.** *Implicit* means position comes
  from `sz`; a stored index needs `O(n)` repair per reversal.
- **One append, one flush.** 2·10⁵ characters through `System.out` one
  at a time is trap 2 of 00-Java-Toolkit.md §4.

## 8. Interview angle

- The probe is **"why can't a segment tree do this?"** A segment tree is
  indexed by fixed positions and reversal permutes positions; you need
  keys that are relative — a balanced BST by rank. That sentence is
  most of the answer.
- The follow-up is **"now add insert, delete, cut-and-paste"** (CSES
  2072). All of them are the same two primitives: `split` the piece out,
  `merge` it back elsewhere. That is the real reason to learn a treap
  rather than a red-black tree.
- The next follow-up, **"add range sum"**, is literally problem 2074.
  Note which tags survive a reversal (sum, min, max, count) and which
  need a mirrored copy alongside (longest increasing run).
- **Transfers to** LC 1206 (Design Skiplist) and every "design a text
  editor buffer" question: a rope is what a production editor uses so
  that inserting at the front of a 10 MB file is not `O(file)`.
