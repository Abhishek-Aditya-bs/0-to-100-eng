# 01. Distinct Numbers

> **CSES 1621** · [Task page](https://cses.fi/problemset/task/1621)
> **Difficulty** ★★☆☆☆ · **Pattern** Sort, then scan adjacent pairs
> **LeetCode cousin** Contains Duplicate (LC 217) — same machinery,
> a different question asked of it
> **Harness** FastIO required

---

## 1. The problem

You are given a list of `n` integers. Count how many **different**
values appear in it. Duplicates collapse to one; the order of the
input is irrelevant.

**Input.** First line: the integer `n`. Second line: `n` integers
`x₁ x₂ … xₙ`.

**Output.** Print one integer — the number of distinct values.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| `xᵢ` | `1 ≤ xᵢ ≤ 10⁹` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input
5
2 3 2 2 3

Output
2
```

The five values are `2, 3, 2, 2, 3`. Throw away repeats and you are
left with the set `{2, 3}` — two elements.

---

## 2. What is really being asked

**This is "build a set, report its size", with the set forbidden.**
The mathematical answer is `|{x₁, …, xₙ}|` and nothing more. The whole
problem is *how you represent that set* inside a 1.00 s Java budget,
which is exactly the skill CSES is testing in this section.

**The value range is the trap.** `xᵢ` reaches `10⁹`, so you cannot
allocate a `boolean[10⁹ + 1]` marker array — that is a gigabyte, twice
the memory limit. Counting-array tricks are off the table; you need a
structure whose size depends on `n`, not on the value range.

**Sorting turns a global question into a local one.** "Is this value
new?" is a question about the whole prefix — expensive. After sorting,
equal values are contiguous, so it collapses to "is this element
different from the one immediately to its left?" — a single
comparison. That reduction is the transferable idea, and it is the
same move behind LC 26, LC 217 and LC 219.

---

## 3. Brute force

**The honest first idea, said out loud.** "For each element, look back
over everything before it. If nothing earlier equals it, it is the
first sighting of that value, so count it." Correct, and it needs no
extra memory at all.

**Cost.** Time `O(n²)`, space `O(1)`.

```
n = 2·10⁵  ⇒  n²/2 = 2·10¹⁰ comparisons
Java ≈ 10⁸ simple ops/s  ⇒  ~200 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** the backward scan does twenty billion comparisons,
about two hundred seconds of work against a one-second limit.

- `10⁸ ops/s` — the toolkit's Java budget for array-only loops
- `n²/2` rather than `n²` because element `i` only looks at `i`
  predecessors; halving a number that is 200× over budget saves
  nothing

**The near-miss variant matters more here.** `HashSet<Integer>` is
`O(n)` and does pass — but it is the version that loses points. Every
`add` boxes an `int`, hashes it, and may chase a bucket chain. Boxed
collections in a hot loop cost an order of magnitude (toolkit §5),
dropping you to ~`10⁷` ops/s. At `n = 2·10⁵` that still fits — but the
same reflex TLEs the moment `n` reaches `10⁶`.

---

## 4. Optimal approach

Sort the array, then count the positions whose left neighbour differs.

```
 input    2   3   2   2   3
                │
                ▼  sort
 sorted   2   2   2   3   3
          ▲           ▲
          │           └── a[i] ≠ a[i-1] → new value, count it
          └────────────── index 0 always counts

 blocks  └── 2 ──┘ └─ 3 ─┘        distinct = 2
```

**Why the scan is complete.** Sorting groups equal values into
contiguous blocks. A block's first element is the only one whose left
neighbour is different, so the scan fires exactly once per block, and
blocks correspond one-to-one with distinct values.

**The steps.**

1. Read `n` and the `n` values into an `int[]`.
2. Shuffle, then `Arrays.sort`. The shuffle is toolkit trap 4: the
   dual-pivot quicksort behind `Arrays.sort(int[])` has an
   adversarial `O(n²)` worst case, and a random permutation makes any
   crafted input harmless.
3. Start `distinct = 1` — the constraints guarantee `n ≥ 1`, so index
   `0` always exists and always begins a block.
4. For `i` from `1` to `n − 1`, increment when `a[i] ≠ a[i − 1]`.

**Invariant.** After processing index `i`, `distinct` equals the
number of distinct values in the sorted prefix `a[0…i]` — because a
value is counted at, and only at, the leftmost position where it
occurs.

**The `O(n)` alternative, honestly.** A hash set is asymptotically
better. It is still the wrong choice on this judge: `log₂(2·10⁵) ≈ 18`
cache-friendly comparisons beat `2·10⁵` object allocations. For `O(n)`
without boxing, hand-roll an open-addressing `int[]` table — a good
thing to *say* in an interview, rarely worth typing.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Random;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int[] a = new int[n];
        for (int i = 0; i < n; i++) a[i] = io.nextInt();

        shuffleSort(a);

        int distinct = 1;          // n >= 1, so a[0] always counts
        for (int i = 1; i < n; i++) {
            if (a[i] != a[i - 1]) distinct++;
        }

        io.println(distinct);
        io.flush();                // nothing prints without this
    }

    // shuffle first: kills quicksort's adversarial worst case
    static void shuffleSort(int[] a) {
        Random rnd = new Random();
        for (int i = a.length - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1);
            int t = a[i]; a[i] = a[j]; a[j] = t;
        }
        Arrays.sort(a);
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
| Backward scan | `O(n²)` | `O(1)` | TLE (~200 s) |
| `boolean[10⁹]` | `O(n)` | `O(10⁹)` | MLE — 1 GB |
| `HashSet<Integer>` | `O(n)` | `O(n)` boxed | Accepted, fragile |
| Shuffle + sort | `O(n log n)` | `O(n)` | **Accepted**, best |

---

## 7. Gotchas

- **`n = 1` is legal.** Seeding `distinct = 1` and looping from `i = 1`
  handles it; seeding `0` and looping from `0` reads `a[-1]`.
- **No `long` is needed anywhere.** The answer is at most `n = 2·10⁵`.
  One of the few problems here where trap 3 does *not* bite.
- **Do not allocate on the value range.** `xᵢ ≤ 10⁹` means a marker
  array is 1 GB against a 512 MB limit. The bound to allocate against
  is always `n`, never `max(xᵢ)`.
- **Sort the `int[]`, never an `Integer[]`.** That is TimSort on boxed
  objects — toolkit trap 4, ~5× slower here for no benefit.
- **Shuffle before sorting.** Without it, `Arrays.sort(int[])` can be
  driven to `O(n²)` by a crafted test. Three lines of Fisher-Yates
  removes an entire class of hack.

---

## 8. Interview angle

- **What the interviewer probes.** Whether you notice that sorting
  converts a global membership question into a local neighbour
  comparison. Say that sentence out loud — it is the reusable idea,
  and it is what unlocks the rest of this section.
- **The follow-up they ask next.** "Now do it in `O(n)`." You answer:
  hash set, and then immediately name its cost — boxing, rehashing,
  worst-case `O(n)` per lookup on adversarial keys. A candidate who
  says "`O(n)` is asymptotically better but `O(n log n)` on primitives
  is faster at this `n`" is showing judgement, not just recall.
- **The harder follow-up.** "A billion values streaming past once,
  no memory to hold them." That is the sketching family: HyperLogLog
  for an approximate count, external merge sort for an exact one.
- **Where the pattern transfers.** Sort-then-scan-neighbours is the
  engine of LC 217 (Contains Duplicate), LC 26 (Remove Duplicates),
  LC 220 (Contains Duplicate III) and LC 128 (Longest Consecutive
  Sequence), which is the same setup with the opposite question.
