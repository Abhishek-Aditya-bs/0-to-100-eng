# 08. Bubble Sort Rounds II

> **CSES 3152** · [Task page](https://cses.fi/problemset/task/3152)
> **Difficulty** ★★★★☆ · **Pattern** k carries in flight, size-k min-heap
> **LeetCode cousin** Kth Largest Element in a Stream (703)
> **Harness** FastIO required

---

## 1. The problem

Same bubble sort as file 07: one **round** is one left-to-right scan
swapping `a[i]` with `a[i+1]` whenever `a[i] > a[i+1]`. Given `k`,
print the array **after exactly `k` rounds**.

**Input** — line 1: `n` and `k`. Line 2: `n` integers `x₁ … xₙ`.

**Output** — the `n` values of the array after `k` rounds.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| `k` | `0 ≤ k ≤ 10⁹` |
| `xᵢ` | `1 ≤ xᵢ ≤ 10⁹` |
| Time limit | 1.00 s |

**Example**

```
Input          Output
5 2            2 1 3 4 4
3 2 4 1 4
```

Round 1 gives `2 3 1 4 4`, round 2 gives `2 1 3 4 4`. `k` may exceed
the rounds actually needed; the array is then simply sorted.

---

## 2. What is really being asked

**Classification first.** This is a **priority-queue streaming**
problem — it sits with the heap material in
[02 — Sorting and Searching](../02-Sorting-and-Searching/), not with
the Fenwick sweep of file 07. The two Bubble Sort Rounds problems share
a story and share no technique. Recognising that is half the battle:
the `c(j)` counts from part I tell you *how far each element still has
to go*, and that is genuinely not enough to rebuild the ordering.

**Strip the story.** One pass picks up the largest value it has seen
and carries it rightward, dropping it only when something larger
arrives. A pass is a conveyor with **one item in flight**.

**The whole problem in one sentence.** `k` passes are `k` conveyors,
which is one conveyor carrying the **`k` largest values seen so far**.
So sweep the array once holding those `k` values in a min-heap; every
time a new value arrives the heap holds `k+1` and the smallest of them
falls out onto the output. That is the algorithm, complete.

**Why `k ≤ 10⁹` is not scary.** After `n-1` rounds the array is sorted
and further rounds are no-ops, so clamp `k` to `n` immediately.

---

## 3. Brute force

**The honest first idea.** Run `min(k, n)` rounds literally.

**Cost.** Time `O(n · min(k, n))`, space `O(n)`.

```
n = 2·10⁵, k ≥ n  ⇒  2·10⁵ × 2·10⁵ = 4·10¹⁰ comparisons
Java does ~10⁸ simple ops/s  ⇒  ~400 s  ⇒  TLE (limit 1.00 s)
```

**Read it as:** clamping `k` kills the `10⁹` but leaves a quadratic,
and the quadratic is what the test set is built to punish.

**The natural second idea, and why it fails.** Reuse part I: each round
drops every element's "bigger values still to my left" count `c(j)` by
one, so `c(j) = max(0, c₀(j) − k)` is computable in `O(n log n)`. Dead
end. The counts constrain the answer but do not construct it — you
would still have to find the single arrangement realising all `n`
counts at once, with the in-flight elements interleaved among the
settled ones. There is no cheap decode.

**Read it as:** part I asks *when* the process stops — a maximum over
independent per-element counts. Part II asks what the array looks like
mid-flight, which is a global arrangement, and needs a different
object entirely.

---

## 4. Optimal approach

**Step 1 — what one pass really computes.** Scan with a carry holding
the running maximum. At each position the smaller of the carry and the
incoming value is deposited; the larger continues:

```
b[j] = min( max(a[0..j]), a[j+1] )   for j ≤ n-2
b[n-1] = max(a[0..n-1])
```

**Read it as:** position `j` receives the loser of a fight between the
biggest value so far and the next value; the winner stays in flight.

- `b` — the array after one round
- `max(a[0..j])` — the carry at the moment the scan reaches `j`

**Step 2 — rewrite that as a heap of capacity 1.** Push `a[i]`; if the
heap now holds 2, pop the smaller onto the output. On `3 2 4 1 4` that
pops `2, 3, 1, 4` and drains `4`, giving `2 3 1 4 4` — exactly one
bubble round. The heap of size 1 *is* the carry.

**Step 3 — the leap: raise the capacity to `k` and nothing else.**

```
k = 2     a = 3  2  4  1  4        two carries in flight

 i=0   push 3    heap {3}
 i=1   push 2    heap {2,3}
 i=2   push 4    heap {2,3,4} pop 2   b[0] = 2
 i=3   push 1    heap {1,3,4} pop 1   b[1] = 1
 i=4   push 4    heap {3,4,4} pop 3   b[2] = 3
 drain ascending                      b[3] = 4, b[4] = 4

 b = 2  1  3  4  4        ← exactly two bubble rounds ✓
```

The conveyor picture, which is the thing to remember:

```
        ┌──── in flight: the k largest values seen so far ────┐
  a  →  │                                                     │ ← a[i]
        └─────────────────────────────────────────────────────┘
                              │ the smallest of the k+1
                              ▼
  b  …  b[i-k]
```

**Step 4 — why raising the capacity is the right generalisation.**
After one round, positions `0…j` hold `a[0…j+1]` minus its maximum —
that maximum is still riding the carry. So `max(b[0..j])` is the
**second** largest of `a[0..j+1]`, and by induction after `k` rounds
the prefix maximum is the `(k+1)`-th largest of `a[0..j+k]`. Unrolling
the recurrence gives

```
after k rounds, position j holds
    min( m-th largest of a[0..j+m-1]  for m = 1..k ,  a[j+k] )
```

That `min` collapses — going from `m` to `m+1` adds one element to the
prefix while asking one rank deeper, which can only lower the value —
so it is just `min(k-th largest of a[0..j+k-1], a[j+k])`.

**Read it as:** the value landing at position `j` is the smallest of
`{the k biggest values before a[j+k]} ∪ {a[j+k]}` — which is precisely
"push `a[j+k]`, then pop the minimum of a size-`k+1` heap".

**Invariant.** After processing `a[0..i]` the heap holds exactly the
`k` largest values of `a[0..i]`, and positions `0 … i-k` of the output
are final. Draining the heap ascending into the last `k` slots gives
the classic "after `k` rounds the last `k` positions hold the `k`
largest, sorted" fact for free.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    static int[] h;      // min-heap of the in-flight values
    static int hs = 0;

    static void push(int v) {
        int i = hs++;
        h[i] = v;
        while (i > 0) {
            int p = (i - 1) >> 1;
            if (h[p] <= h[i]) break;
            int t = h[p]; h[p] = h[i]; h[i] = t;
            i = p;
        }
    }

    static int pop() {
        int top = h[0];
        h[0] = h[--hs];
        int i = 0;
        while (true) {
            int l = 2 * i + 1, r = l + 1, s = i;
            if (l < hs && h[l] < h[s]) s = l;
            if (r < hs && h[r] < h[s]) s = r;
            if (s == i) break;
            int t = h[s]; h[s] = h[i]; h[i] = t;
            i = s;
        }
        return top;
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        long k = io.nextLong();
        int kk = (int) Math.min(k, n);   // extra rounds do nothing
        int[] a = new int[n];
        for (int i = 0; i < n; i++) a[i] = io.nextInt();

        h = new int[n + 1];
        int[] b = new int[n];
        for (int i = 0; i < n; i++) {
            push(a[i]);
            if (hs > kk) b[i - kk] = pop();   // smallest falls out
        }
        for (int j = n - hs; j < n; j++) b[j] = pop();  // drain asc

        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) {
            sb.append(b[i]);
            sb.append(i + 1 == n ? '\n' : ' ');
        }
        System.out.print(sb);        // one write, never in a loop
    }

    // ------ input half of the harness, 00-Java-Toolkit.md §3 ------
    static class FastIO {
        private final DataInputStream in;
        private final byte[] buf = new byte[1 << 16];
        private int ptr = 0, len = 0;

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
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at max n |
|---|---|---|---|
| Simulate rounds | `O(n · min(k,n))` | `O(n)` | ~400 s, TLE |
| Size-k min-heap | `O(n log k)` | `O(n)` | ~25 ms, AC |

`n log k` at `n = 2·10⁵` is under `4·10⁶` sift steps, and the heap is a
primitive `int[]` — no boxing anywhere in the loop.

---

## 7. Gotchas

- **Clamp `k` before using it as an offset.** `k` reaches `10⁹` and
  `b[i - kk]` must be a legal index. `kk = min(k, n)` suffices: with
  `kk = n` nothing pops in the loop and the drain emits the whole
  array sorted, which is correct.
- **`k = 0` must round-trip the input unchanged.** No special case
  needed: `hs > 0` fires on every push, so each value pops instantly.
- **The heap is a multiset, not a set.** `[4, 4]` must keep both
  copies; anything deduplicating breaks on the sample itself.
- **Drain by repeated `pop()`.** Dumping `h[0..hs-1]` as-is is wrong —
  a binary heap is not sorted beyond its root.
- **Never `println` inside the output loop** (trap 2): `2·10⁵` calls
  can cost more than the whole algorithm. And
  `PriorityQueue<Integer>` is trap 7 — it passes here, but the
  hand-rolled `int[]` heap is ~3× faster.

---

## 8. Interview angle

- The interviewer wants to see you refuse to simulate. Say "one pass
  carries one running maximum, so `k` passes carry the top `k`" and
  the rest is mechanical.
- **Expected follow-up:** "how many rounds until sorted?" — that is
  file 07, and the honest answer is that it needs a *different* tool
  (a Fenwick sweep for `max c₀`), not a tweak of this one.
- **Second follow-up:** "stream it, `O(k)` memory." Already done —
  the code emits `b[i-k]` the moment `a[i]` arrives.
- **Transfers to:** LeetCode 703 (Kth Largest Element in a Stream) and
  the "top-k of a stream" question that shows up in every data-platform
  interview — same size-`k` heap, same `O(n log k)`.
