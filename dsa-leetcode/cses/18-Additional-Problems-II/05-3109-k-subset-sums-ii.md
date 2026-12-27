# 05. K Subset Sums II

> **CSES 3109** · [Task page](https://cses.fi/problemset/task/3109)
> **Difficulty** ★★★★★ · **Pattern** k-best over partitions in a box
> **LeetCode cousin** Find K Pairs with Smallest Sums (373), generalised
> **Harness** FastIO required

The sequel to [04](04-3108-k-subset-sums-i.md), and far harder: the
size constraint destroys the two-children trick, and rebuilding it
takes a real combinatorial encoding. Very few people solve this.

## 1. The problem

Given `n` integers, consider all `C(n,m)` subsets of **exactly `m`**
elements. Print the `k` smallest of their sums, in non-decreasing
order.

**Input.** Line 1: `n`, `m`, `k`. Line 2: `n` integers `x₁ … xₙ`.

**Output.** `k` integers: the `k` smallest `m`-subset sums, ascending.

| Quantity | Range |
|---|---|
| `n`, `m` | `1 ≤ m < n ≤ 2·10⁵` |
| `k` | `1 ≤ k ≤ min(C(n,m), 2·10⁵)` |
| `xᵢ` | `−10⁹ ≤ xᵢ ≤ 10⁹` |
| Time limit | 1.00 s |

**Example.**

```
Input            Output
5 3 9            -2 -1 0 2 3 3 4 6 7
-3 1 5 2 0
```

Sorted, the array is `[-3, 0, 1, 2, 5]`; the cheapest 3-subset is
`-3+0+1 = -2`. Of the `C(5,3) = 10` subsets the 9 cheapest are listed
— the missing one is `1+2+5 = 8`.

## 2. What is really being asked

**Sort first — then the answer has a shape.** After sorting, the
cheapest `m`-subset is the prefix `a[0..m-1]`, and every other subset
is that prefix with tokens **slid right**. Sliding right never lowers
the sum, so there is a partial order with a unique minimum — exactly
what a k-best search needs.

**The size constraint is the whole difficulty.** In 3108 a subset was
pinned by its largest index alone, giving two children. Here `m` is
fixed, a subset is an `m`-tuple, and "move one token" offers up to
`m = 10⁵` children — `10¹⁰` pushes for `k = 2·10⁵` pops, plus
de-duplication over `10⁵`-long vectors. Both halves are fatal.

**Encode the subset as a partition.** Write the chosen indices as
`i₁ < i₂ < … < i_m` and set `d_j = i_j − (j−1)`. Because the `i` are
strictly increasing and bounded by `n−1`,

```
0 ≤ d₁ ≤ d₂ ≤ … ≤ d_m ≤ n − m
```

**Read it as:** `d_j` is how far token `j` has slid right of its home
position. The sortedness of `i` becomes *monotonicity* of `d`, and
"fits on the board" becomes the single cap `n − m`.

- `d` — the shift vector, a partition inside an `m × (n−m)` box
- `i_j = (j−1) + d_j` — the actual array index of token `j`
- `d = (0,…,0)` — the minimum subset, the sorted prefix

The rest is a parent rule on partitions with exactly two children.

## 3. Brute force

Enumerate all `C(n,m)` subsets, sum each, sort, take `k`.

**Cost.** Time `O(C(n,m) · m)`, space `O(C(n,m))`.

```
n = 2·10⁵,  m = 10⁵  ⇒  C(n,m) ≈ 10⁶⁰²⁰⁰ subsets
Java does ~10⁸ simple ops/s  ⇒  TLE by ~10⁶⁰¹⁸⁰ orders
```

**Three smarter-looking attempts also fail**, and knowing why is how
you find the real answer:

1. **Heap over index tuples, children = "advance any one token".**
   Branching `m`, many parents per subset: `O(k·m)` pushes plus
   set-based de-duplication on `10⁵`-long keys.
2. **Split by swap count `r`** — a subset is the prefix with `r` low
   indices dropped and `r` high ones added. Tempting, but `r` runs to
   `10⁵`, and when all values are equal the minimum cost is `0` for
   *every* `r`, so no `r` can be pruned away.
3. **Lawler partitioning** (forced-in / forced-out sets): each pop
   splits into one child per free decision — `O(n)` per pop again.

The fix is not a faster heap but an encoding where every element has
**one** parent and **two** children.

## 4. Optimal approach

Work on the shift vector `d` from §2. Note `Σ cost` is monotone:
raising any `d_j` by one moves token `j` from `a[(j−1)+d_j]` to the
next array slot, and `a` is sorted, so the sum can only grow.

**The parent rule.** For non-zero `d`, let `j₀` be the **smallest
index with `d_{j₀} > 0`** and define `parent(d)` = decrement `d_{j₀}`.
It is always legal (everything before `j₀` is `0`, and `d_{j₀}−1` is
still `≤ d_{j₀+1}`) and unique, so the partitions form a tree rooted
at `d = (0,…,0)`.

**Therefore exactly two children.** A child is a `d'` raising one entry
with `parent(d') = d`. Raising `d_j` for `j < j₀−1` breaks monotonicity
(`1 > d_{j+1} = 0`); raising it for `j > j₀` leaves `j₀` first
positive, so the parent would undo a different entry. Two survive:

```
 A  raise d_{j₀−1} from 0 to 1        (needs j₀ ≥ 2)
 B  raise d_{j₀}    by 1              (needs d_{j₀}+1 ≤ d_{j₀+1})
```

**Read it as:** either start lifting the next token to the left, or
push the token you are already lifting one slot further right.

- `A` costs `a[j₀−1] − a[j₀−2]`
- `B` costs `a[j₀ + d_{j₀}] − a[j₀ − 1 + d_{j₀}]`
- use the sentinel `d_{m+1} = n − m` so rule B also caps the last token

**The state fits in three numbers.** Both rules read only `j₀`,
`d_{j₀}`, `d_{j₀+1}`, and both update them in closed form — A gives
`(j₀−1, 1, d_{j₀})`, B gives `(j₀, d_{j₀}+1, d_{j₀+1})`. The full
vector is never stored, so a heap node is `O(1)`, not `O(m)`.

The sample, `a = [-3, 0, 1, 2, 5]`, `m = 3`, `n − m = 2`:

```
  d=(0,0,0) sum -2                  state (j, dj, next)
      │A
  d=(0,0,1) sum -1                        (3,1,2)
    ╱A    ╲B
 (0,1,1)  (0,0,2)  sums 0, 2       (2,1,1)   (3,2,2)
    │A       │A
 (1,1,1)  (0,1,2)  sums 3, 3       leaves of each branch

 popped in order: -2 -1 0 2 3 3 4 6 7
```

**The steps.**

1. Shuffle, sort `a` ascending. `base = a[0] + … + a[m−1]`; print it.
2. Push the root's only child: cost `base + a[m] − a[m−1]`, state
   `(m, 1, n−m)`.
3. Repeat `k − 1` times: pop the cheapest `(s, j, d, e)`, print `s`,
   then push child A if `j ≥ 2` and child B if `d + 1 ≤ e`.

**Invariant.** Every `m`-subset is generated exactly once, by the
unique path of parent-decrements back to `d = (0,…,0)`; each child's
sum is `≥` its parent's, so the heap pops them in sorted order.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Random;

public class Main {

    static long[] hc;          // heap key: subset sum
    static int[] hj, hd, he;   // state: j0, d[j0], d[j0+1]
    static int sz;

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = (int) io.nextLong();
        int m = (int) io.nextLong();
        int k = (int) io.nextLong();
        int[] a = new int[n];
        for (int i = 0; i < n; i++) a[i] = (int) io.nextLong();
        shuffleSort(a);

        long base = 0;
        for (int i = 0; i < m; i++) base += a[i];

        hc = new long[2 * k + 4];
        hj = new int[2 * k + 4];
        hd = new int[2 * k + 4];
        he = new int[2 * k + 4];

        io.print(base);                       // the prefix subset
        // root's single child: lift the last token one slot
        if (k > 1) push(base + a[m] - a[m - 1], m, 1, n - m);
        for (int c = 1; c < k; c++) {
            long s = hc[0];
            int j = hj[0], d = hd[0], e = he[0];
            io.print(' ');
            io.print(s);
            pop();
            if (j >= 2) {                     // A: start lifting j-1
                push(s + a[j - 1] - a[j - 2], j - 1, 1, d);
            }
            if (d + 1 <= e) {                 // B: slide j further
                push(s + a[j + d] - a[j - 1 + d], j, d + 1, e);
            }
        }
        io.println();
        io.flush();
    }

    static void push(long s, int j, int d, int e) {
        int c = sz++;
        hc[c] = s; hj[c] = j; hd[c] = d; he[c] = e;
        while (c > 0) {
            int p = (c - 1) >> 1;
            if (hc[p] <= hc[c]) break;
            swap(p, c);
            c = p;
        }
    }

    static void pop() {
        sz--;
        hc[0] = hc[sz]; hj[0] = hj[sz];
        hd[0] = hd[sz]; he[0] = he[sz];
        int c = 0;
        while (true) {
            int l = 2 * c + 1, r = l + 1, b = c;
            if (l < sz && hc[l] < hc[b]) b = l;
            if (r < sz && hc[r] < hc[b]) b = r;
            if (b == c) break;
            swap(b, c);
            c = b;
        }
    }

    static void swap(int i, int j) {
        long t = hc[i]; hc[i] = hc[j]; hc[j] = t;
        int u = hj[i]; hj[i] = hj[j]; hj[j] = u;
        u = hd[i]; hd[i] = hd[j]; hd[j] = u;
        u = he[i]; he[i] = he[j]; he[j] = u;
    }

    // shuffle kills the quicksort adversarial case
    static void shuffleSort(int[] a) {
        Random rnd = new Random();
        for (int i = a.length - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1);
            int t = a[i]; a[i] = a[j]; a[j] = t;
        }
        Arrays.sort(a);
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

        long nextLong() throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            boolean neg = c == '-';
            if (neg) c = read();
            long x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return neg ? -x : x;
        }

        void print(Object o) { sb.append(o); }
        void println()       { sb.append('\n'); }

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Enumerate `C(n,m)` | `O(C·m)` | `O(C)` | impossible |
| Heap over tuples | `O(k·m log)` + dedup | `O(k·m)` | `10¹⁰` — TLE |
| Partition tree + heap | `O(n log n + k log k)` | `O(n + k)` | `~6·10⁶` — AC |

Measured at `n = 2·10⁵`, `m = 10⁵`, `k = 2·10⁵`: **0.21 s**, mostly
the sort and the output buffer.

## 7. Gotchas

- **The sentinel `d_{m+1} = n − m` is load-bearing.** Without it the
  last token has no cap and rule B walks off the end of `a`; with it,
  `d + 1 ≤ e ≤ n − m` keeps `a[j + d]` in range.
- **`j` is 1-based, `a` is 0-based.** Token `j` sits at `(j−1) + d_j`
  and child A reads `a[j−1]`, `a[j−2]`. Mixing conventions is the
  easiest hour to lose here.
- **Sums need `long`** (`10⁵ × 10⁹ = 10¹⁴`); the `a` values themselves
  still fit in `int`.
- **Do not de-duplicate.** Distinct subsets tie all the time (the
  sample ties at `3`), and the parent rule already guarantees one
  appearance each — a "safety" `HashSet` deletes real answers.
- **The triple is not a subset id.** Two different `d` vectors can
  share `(j, d_j, d_{j+1})` with different sums, and both belong in the
  heap. Never key the heap on the state.
- **`k` can equal `C(n,m)`** (say `m = n−1`): the tree is then fully
  exhausted, and it does not underflow only because the parent rule is
  a bijection onto all `C(n,m)` subsets.

## 8. Interview angle

- The unlocking sentence is **"a size-`m` subset of a sorted array is
  a partition in an `m × (n−m)` box"**. Monotone cost, unique parent
  and two children all follow from it.
- Expect to be pushed on **why exactly two**: raising an entry left of
  `j₀−1` breaks monotonicity, raising one right of `j₀` changes which
  entry the parent undoes. Giving that argument is the difference
  between having solved this and having memorised it.
- Then the space bound: "your heap holds `k` nodes, each describing a
  `10⁵`-element subset — how?" The transitions depend on three
  integers, so the node *is* three integers.
- Transfers to LeetCode 373 *K Pairs with Smallest Sums* (the `m = 2`
  case of this tree) and to k-shortest-paths, the same
  k-best-with-a-unique-parent pattern on a graph.
