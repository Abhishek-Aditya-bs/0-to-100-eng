# 28. Nearest Smaller Values

> **CSES 1645** · [Task page](https://cses.fi/problemset/task/1645)
> **Difficulty** ★★★☆☆ · **Pattern** Monotonic stack, previous smaller
> **LeetCode cousin** Daily Temperatures — LC 739 · Largest Rectangle — LC 84
> **Harness** FastIO required

## 1. The problem

Given an array of `n` integers, report for **every** position the
nearest position to its **left** holding a strictly smaller value. If
no such position exists, report `0`.

**Input.** First line `n`. Second line `n` integers `x₁ … xₙ`.

**Output.** `n` integers: for each position, the answer described
above, using 1-based positions.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| `xᵢ` | `1 ≤ xᵢ ≤ 10⁹` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input:
8
2 5 1 4 8 3 2 5

Output:
0 1 0 3 4 3 3 7
```

Position 6 holds `3`; walking left past `8` and `4` — both too big —
the first strictly smaller value is the `1` at position 3. Position 3
holds `1`, and nothing to its left is smaller, so it reports `0`.

## 2. What is really being asked

**Most left-neighbours are permanently useless, and you can prove it
the moment they are.** Suppose `j < i` and `xⱼ ≥ xᵢ`. For any future
position `k > i`, if `xⱼ` were small enough to answer `k` then `xᵢ` is
at least as small *and* strictly closer. So `j` can never again be
anybody's nearest smaller value.

**That dominance rule is a discard rule, and discard rules make
stacks.** Sweep left to right; the moment a new element arrives, throw
away every stored candidate it dominates. What survives is a stack of
indices whose values strictly increase from bottom to top, and the
answer for the new element is whatever is left on top.

**This is the "previous smaller element" primitive.** It is the same
machine as next-greater-element, largest-rectangle-in-histogram, and
stock-span. Recognising a problem as one of these four is worth more
than the code, because the code is eight lines.

**Nothing is actually sorted here.** The problem sits in the Sorting
and Searching set because the stack maintains a *sorted* structure
incrementally — an ordered set that only ever needs its smallest
surviving suffix.

## 3. Brute force

**The honest first idea.** For each `i`, walk left until you find a
strictly smaller value.

```
for i in 1..n:
    j = i - 1
    while j >= 1 and x[j] >= x[i]:  j--
    print j   (0 if the walk ran off the left end)
```

**Cost.** Time `O(n²)` worst case, space `O(1)`.

```
worst case: a non-increasing array, e.g. 10⁹, 10⁹−1, 10⁹−2, …
every i walks all the way to position 1
n = 2·10⁵  ⇒  n²/2 = 2·10¹⁰ comparisons
Java does ~10⁸ simple ops/s  ⇒  ~200 s  ⇒  TLE (limit 1.00 s)
```

**Why it is tempting anyway.** On random data the walk stops after a
couple of steps, so this passes every test you invent by hand and dies
on the judge's sorted-descending case. The lesson is to pick the
adversarial input *before* submitting, not after.

The `O(n²)` waste is pure re-scanning: position 7 re-examines the same
`8` and `4` that position 6 already rejected. The stack exists to make
each rejection happen exactly once, ever.

## 4. Optimal approach

Sweep once, keeping a stack of indices whose values strictly increase
from bottom to top. The stack is drawn bottom-left to top-right.

```
 i  x  action                              stack after   answer
 ── ── ─────────────────────────────────── ───────────── ──────
 1  2  empty stack                         [2₁]               0
 2  5  top 2 < 5, keep                     [2₁ 5₂]            1
 3  1  pop 5, pop 2, stack empty           [1₃]               0
 4  4  top 1 < 4, keep                     [1₃ 4₄]            3
 5  8  top 4 < 8, keep                     [1₃ 4₄ 8₅]         4
 6  3  pop 8, pop 4, top 1 < 3             [1₃ 3₆]            3
 7  2  pop 3, top 1 < 2                    [1₃ 2₇]            3
 8  5  top 2 < 5, keep                     [1₃ 2₇ 5₈]         7
```

**Read it as:** subscripts are positions. Before handling `xᵢ`, discard
every stack entry whose value is `≥ xᵢ`; whatever remains on top is the
answer, and then `i` itself is pushed.

**Why popping is safe.** An entry `j` is popped only when some `i > j`
has `xᵢ ≤ xⱼ`. By the dominance argument in §2, `i` beats `j` for every
future query — smaller or equal value, strictly nearer. So `j` is dead,
not merely postponed. ∎

**Why the top is the answer.** The stack's values strictly increase
upward, and by construction it contains exactly those `j < i` for which
no element between `j` and `i` is `≤ xⱼ`. The topmost surviving entry
is therefore the closest position to the left whose value is strictly
below `xᵢ`. If the stack empties, no such position exists — print `0`.

**Why it is linear, not quadratic.** Each index is pushed exactly once
and popped at most once:

```
total pushes ≤ n  ,  total pops ≤ total pushes ≤ n
⇒ the inner while loop runs ≤ n times across the WHOLE sweep
⇒ O(n) total, even though one step can pop 10⁵ entries
```

**Read it as:** amortised analysis — a single iteration can be
expensive, but the expensive work is paid for by pushes that already
happened, so the average over the whole run is constant.

**The steps.**

1. Keep two parallel `int[n]` stacks: values and positions.
2. Read `xᵢ` one at a time; no array of the input is needed.
3. While the stack is non-empty and its top value is `≥ xᵢ`, pop.
4. Append the top's position, or `0` if empty, to the output buffer.
5. Push `(xᵢ, i)` and continue.

**Invariant.** Before step `i`, the stack holds exactly the positions
`j < i` such that every element strictly between `j` and `i` is greater
than `xⱼ`, and their values increase from bottom to top.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int[] stVal = new int[n];   // strictly increasing upward
        int[] stPos = new int[n];   // 1-based positions
        int top = 0;

        StringBuilder out = new StringBuilder();
        for (int i = 1; i <= n; i++) {
            int v = io.nextInt();
            // >= because the answer must be STRICTLY smaller
            while (top > 0 && stVal[top - 1] >= v) top--;
            out.append(top == 0 ? 0 : stPos[top - 1]);
            out.append(i < n ? ' ' : '\n');
            stVal[top] = v;
            stPos[top] = i;
            top++;
        }
        io.print(out);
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

The input array is never stored — the stack is the only state, so peak
memory is two `int[n]` arrays plus the output buffer.

## 6. Complexity

| Approach | Time | Space | Verdict at n = 2·10⁵ |
|---|---|---|---|
| Walk left from each i | `O(n²)` | `O(1)` | ~200 s on sorted input |
| `TreeMap` of seen values | `O(n log n)` | `O(n)` | boxed, ~1 s, risky |
| Monotonic stack | `O(n)` | `O(n)` | ~0.1 s, clean AC |

## 7. Gotchas

- **`>` versus `>=` in the pop test decides equal values.** The problem
  says *strictly* smaller, so pop while `top ≥ v`. With `>` the array
  `3 3 3` prints `0 1 2`; the correct output is `0 0 0`.
- **`println` per element is toolkit trap 2.** `2·10⁵` calls cost
  seconds on their own. One `StringBuilder`, one flush at the end —
  and this problem is where that rule actually bites, because both the
  input and the output are large.
- **The answers are positions, not values.** Push the index alongside
  the value; a stack of values alone cannot answer the question.
- **`ArrayDeque<Integer>` works but boxes** (trap 7). Two `int[n]`
  arrays and one `top` cursor are faster and cannot autobox by
  accident. There is no reason to reach for a collection here.
- **A strictly decreasing input is the test that matters.** It makes
  the stack grow to `n` and then collapse entirely, exercising both the
  `int[n]` sizing and the empty-stack `0` branch. Run it locally.
- **`n = 1` must print `0`** followed by a newline. The loop's
  `i < n ? ' ' : '\n'` handles the single-element line correctly.

## 8. Interview angle

- **What is probed:** can you spot a *discard rule*? Every monotonic
  stack problem is the same two sentences — "if a later element
  dominates an earlier one, the earlier one is dead" plus "so keep the
  survivors in a stack". Say the dominance argument out loud before
  writing code; that is the signal being measured.
- **The follow-up they always ask:** "prove it is `O(n)` when one
  iteration can pop a hundred thousand items." The amortised answer —
  `n` pushes total, so `n` pops total — is short, and candidates who
  cannot give it are usually pattern-matching rather than reasoning.
- **The second follow-up:** "now do nearest smaller on the *right* too,
  and use both." That is LC 84 Largest Rectangle in Histogram: each bar
  extends between its previous-smaller and next-smaller boundaries, so
  two sweeps of this exact code solve a Hard problem outright.
- **Transfers to:** LC 739 Daily Temperatures, LC 496 and LC 503 Next
  Greater Element, LC 84 Largest Rectangle, LC 85 Maximal Rectangle,
  LC 901 Online Stock Span, and CSES 1142 Advertisement, which is LC 84
  with a different story.
