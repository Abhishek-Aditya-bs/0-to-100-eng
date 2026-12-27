# 27. Stick Divisions

> **CSES 1161** · [Task page](https://cses.fi/problemset/task/1161)
> **Difficulty** ★★★☆☆ · **Pattern** Huffman merging, run backwards
> **LeetCode cousin** Minimum Cost to Connect Sticks (1167)
> **Harness** FastIO required (`n = 2·10⁵` integers)

---

## 1. The problem

You hold one stick of length `x` and must end up with exactly the `n`
sticks of lengths `d₁ … dₙ` (their total is already `x`). One move cuts
one stick into two, and it costs the **length of the stick you cut**.
Print the minimum total cost.

**Input** — line 1: `x` and `n`. Line 2: `d₁ … dₙ`.

**Output** — one integer: the minimum cost.

| Quantity | Bound |
|---|---|
| `x` | `1 ≤ x ≤ 10⁹` |
| `n` | `1 ≤ n ≤ 2·10⁵` |
| pieces | `Σ dᵢ = x` |
| Time limit | 1.00 s |

**Example**

```
Input        Output
8 3          13
2 3 3
```

Cut the `8` into `3` and `5` (cost 8), then the `5` into `2` and `3`
(cost 5). Total `13`.

---

## 2. What is really being asked

**Run the movie backwards.** A cut turns one stick into two; played in
reverse, a *merge* turns two sticks into one and costs the sum of the
two. Start from the `n` pieces and merge until one stick of length `x`
remains. The cost is identical either way, and merging is the direction
you already know how to be greedy about.

**The process is a binary tree.** Leaves are the `n` final pieces, each
internal node is a stick that got cut, and its weight is the sum of its
subtree. Every internal node is paid for exactly once, so

```
total cost = Σ over internal nodes of (node weight)
           = Σ over leaves of  dᵢ · depth(i)
```

**Read it as:** a piece's length gets charged once for every cut above
it in the tree, so the cost is the depth-weighted sum of the pieces.

- `depth(i)` — how many cuts separate the final piece `i` from the
  original stick; the root has depth `0`
- the two forms are equal because a leaf's length appears in the weight
  of every ancestor, and it has exactly `depth(i)` of them

**So this is Huffman coding.** "Minimise `Σ dᵢ · depth(i)` over binary
trees with given leaf weights" is the Huffman problem word for word.
Long pieces belong near the root, short pieces can afford to be deep.

---

## 3. Brute force

The honest first idea: try every cut order. At each step pick a stick
and a way to break its multiset of pieces into two nonempty groups,
recurse on both.

**Cost.** Over a set of `n` pieces this is a subset DP:
`f(S) = min over nonempty proper subsets T ⊂ S of f(T) + f(S∖T) + Σ S`.
Time `O(3ⁿ)`, space `O(2ⁿ)`.

```
n = 20   ⇒  3ⁿ ≈ 3.5·10⁹   (already minutes)
n = 2·10⁵ ⇒  not a number you can write down
```

**And the two natural greedies are wrong.** "Cut as evenly as possible"
on `d = [1,2,3,4]`, `x = 10`, gives `5 + 5` then two more cuts: cost
`10 + 5 + 5 = 20`. Huffman gives `19`. "Always cut the largest piece
off first" on `d = [1,1,1,1,4]`, `x = 8`, costs `8+4+3+2 = 17`, while
Huffman costs `16`.

**Read it as:** balance is the wrong instinct here. What you want is to
keep the *small* pieces together so they pay repeatedly for a small sum,
not to keep the halves equal.

---

## 4. Optimal approach

Merge the two smallest sticks, repeat.

```
pieces 2 3 3            merge the two smallest: 2 and 3

            8   ← cost 8            depth of 3 (right leaf) = 1
           / \                      depth of 2             = 2
          3   5   ← cost 5          depth of 3 (left leaf)  = 2
             / \
            2   3

total = 8 + 5 = 13
Σ dᵢ·depth = 3·1 + 2·2 + 3·2 = 3 + 4 + 6 = 13   ✓ same number
```

**Step 1 — the two smallest pieces sit deepest, and are siblings.**
Take an optimal tree. Its deepest internal node has two leaf children.
If either is not one of the two smallest pieces, swap it with a smaller
piece nearer the root: a smaller weight moves deeper, a larger weight
moves shallower, so `Σ dᵢ·depth(i)` cannot increase. So some optimal
tree has the two smallest as sibling leaves at maximum depth.

**Step 2 — merging them shrinks the problem exactly.** Replace those
two leaves `p, q` by one leaf of weight `p + q`. Every tree on the new
multiset corresponds to a tree on the old one with cost larger by
exactly `p + q`, the same constant for all of them. So an optimum of
the smaller problem plus `p + q` is an optimum of the original.

**Step 3 — repeat `n − 1` times**, adding each merge's sum to the
answer. That is Huffman, and steps 1 and 2 are its proof.

**Invariant.** After `k` merges, the running total equals the cost of
the cheapest cut plan for the `n − k` sticks currently on the table,
plus the cost already paid.

**Step 4 — get the two smallest without a heap of boxed `Long`s.**
Sort the input once. Keep two FIFO queues: `d[]` (the sorted input) and
`mg[]` (the merge results). **Merge results come out non-decreasing**,
because each new sum is at least as large as the previous one — its two
inputs were the two smallest available at a later moment. So each queue
is already sorted, and the global minimum is the smaller of the two
heads. That is `O(1)` per step and `O(n)` total after the sort.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Random;

public class Main {

    static int[] d;               // input pieces, sorted ascending
    static long[] mg;             // merged sums, produced ascending
    static int qa = 0, qb = 0, end = 0;

    // smallest unused value across the two already-sorted queues
    static long poll() {
        if (qa < d.length && (qb == end || d[qa] <= mg[qb]))
            return d[qa++];
        return mg[qb++];
    }

    // toolkit trap 4: shuffle, then sort primitives
    static void shuffleSort(int[] a) {
        Random rnd = new Random();
        for (int i = a.length - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1);
            int t = a[i]; a[i] = a[j]; a[j] = t;
        }
        Arrays.sort(a);
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        io.nextInt();             // x is implied by the pieces
        int n = io.nextInt();
        d = new int[n];
        for (int i = 0; i < n; i++) d[i] = io.nextInt();
        shuffleSort(d);           // kills quicksort worst case
        mg = new long[n];

        long cost = 0;
        for (int step = 0; step < n - 1; step++) {
            long s = poll() + poll();
            cost += s;            // pay the parent stick's length
            mg[end++] = s;
        }
        io.println(cost);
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
            int x = 0;
            while (c >= '0') { x = x * 10 + c - '0'; c = read(); }
            return x;
        }

        void println(Object o) { sb.append(o).append('\n'); }

        void flush() { System.out.print(sb); System.out.flush(); }
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Subset DP over cut orders | `O(3ⁿ)` | `O(2ⁿ)` | dead past `n ≈ 20` |
| Huffman with a boxed heap | `O(n log n)` | `O(n)` | passes, ~3× slower |
| Sort + two sorted queues | `O(n log n)` | `O(n)` | `2·10⁵` ⇒ ~0.07 s |

---

## 7. Gotchas

- **The total needs `long`.** It is bounded by `x · ⌈log₂ n⌉`, i.e.
  `10⁹ · 18 ≈ 1.8·10¹⁰` — about nine times the `int` ceiling (toolkit
  trap 3). The individual sums fit in `int`; the accumulator does not.
- **`n = 1` means zero cuts.** The loop runs `n − 1` times, so it
  naturally prints `0` — but a `while (queue.size() > 1)` written
  carelessly, or a blind `poll()` twice, throws instead.
- **Do not reach for `PriorityQueue<Long>`.** Every push and poll boxes
  an object (toolkit trap 7); at `4·10⁵` operations that is real time
  and real garbage. The two-queue trick removes the heap entirely.
- **Shuffle before `Arrays.sort(int[])`.** Dual-pivot quicksort has an
  adversarial worst case on primitives (toolkit trap 4); one Fisher-
  Yates pass makes it irrelevant.
- `x` is given but redundant — it always equals `Σ dᵢ`. Read it and
  throw it away rather than trusting it as a loop bound.
- The answer is **not** `x · (n − 1)` nor `Σ dᵢ · log n`; the depths are
  genuinely uneven whenever the pieces are.

---

## 8. Interview angle

- The probe is **"what is the cost actually summing?"** Once you say
  "`Σ dᵢ · depth(i)` over a binary tree", the interviewer knows you
  have seen through the story, and Huffman is the obvious next word.
- The expected follow-up is the **exchange argument** for step 1 — why
  the two smallest must be deepest siblings. Interviewers ask it
  because most candidates can run Huffman but cannot justify it.
- A good harder follow-up: **"what if each cut also costs a fixed fee
  `c`?"** The tree cost becomes `Σ dᵢ·depth(i) + c·(n−1)`; the second
  term is constant, so Huffman is unchanged. Recognising which changes
  do *not* break a greedy is worth as much as the greedy.
- Transfers to LeetCode 1167 (Minimum Cost to Connect Sticks), 1029
  and the whole "merge the two cheapest" family.
