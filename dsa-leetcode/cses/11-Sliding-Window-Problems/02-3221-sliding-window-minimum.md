# 02. Sliding Window Minimum

> **CSES 3221** · [Task page](https://cses.fi/problemset/task/3221)
> **Difficulty** ★★★☆☆ · **Pattern** Monotonic deque, fixed window
> **LeetCode cousin** Sliding Window Maximum (LC 239)
> **Harness** BufferedReader is fine — the input is six numbers

---

## 1. The problem

Build an array from a generator, slide a window of exactly `k`
elements left to right, take the **minimum** of each window, and print
the XOR of all those minimums.

**Input.** Line 1: `n k`. Line 2: `x a b c`, with

```
x₁ = x
xᵢ = (a · xᵢ₋₁ + b) mod c        for i = 2 … n
```

**Read it as:** a linear congruential generator. The seed `x₁` is `x`
verbatim — it is *not* reduced mod `c`.

**Output.** One line: the XOR of all `n − k + 1` window minimums.

| Quantity | Bound |
|---|---|
| `n`, window `k` | `1 ≤ k ≤ n ≤ 10⁷` |
| `x`, `a`, `b` | `0 ≤ · ≤ 10⁹` |
| `c` | `1 ≤ c ≤ 10⁹` |
| Limits | 1.00 s, 512 MB |

**Example**

```
Input           Output
8 5             3
3 7 1 11
```

The array is `[3, 0, 1, 8, 2, 4, 7, 6]`. The four window minimums are
`0, 0, 1, 2`, and `0 ⊕ 0 ⊕ 1 ⊕ 2 = 3`.

---

## 2. What is really being asked

**Min is not invertible.** Problem 01 slid a sum in `O(1)` because you
can subtract the element that leaves. You cannot "unmin" an element: if
the departing element *was* the minimum, the new minimum is some other
element you never bothered to remember. That single fact is the whole
problem.

**So remember the right ones.** The fix is to keep a set of
**candidates** — indices that could still become the minimum of some
future window — and to notice that most indices can be thrown away the
moment they arrive.

**The pruning rule.** If `j < i` and `v[j] ≥ v[i]`, then index `j` is
dead forever. Any window that contains `j` and reaches to `i` or beyond
also contains `i`, and `v[i]` is at least as small. So `j` can never be
the answer while `i` is alive, and `i` outlives `j`. Discard `j`.

**The shape.** Fixed-size window, order-statistic flavour. It is not
the two-heap shape (that is for a *median*, where you need both sides);
for a single extreme, a **monotonic deque** does the same job in `O(1)`
amortized with zero allocation.

---

## 3. Brute force

Out loud: "for each window start, scan its `k` elements and keep the
smallest."

**Cost.** Time `O(n · k)`, space `O(n)`.

```
n = 10⁷, k = 5·10⁶
(n − k + 1) · k ≈ 2.5·10¹³ comparisons
Java does ~10⁸ simple ops/s  ⇒  ~250 000 s  ⇒  TLE (limit 1.00 s)
```

**The tempting `O(n log k)` fix is a heap**, and in Java it is a trap.
`PriorityQueue<Integer>` boxes every element (toolkit trap 7) and runs
at ~10⁷ ops/s, so `10⁷ log k ≈ 2.3·10⁸` boxed operations is ~20 s. Even
a hand-rolled primitive heap with lazy deletion does `10⁷` sift-downs
of depth 23 — several hundred million pointer-chasing steps. The deque
below does `2·10⁷` array writes total, with no `log` anywhere.

---

## 4. Optimal approach

Keep a deque of **indices**, front to back, whose values are strictly
increasing. The front is always the minimum of the current window.

```
v = [3, 0, 1, 8, 2, 4, 7, 6]      n = 8,  k = 5
deque printed as idx(value), front on the LEFT

i=0  push 0              ▸ 0(3)
i=1  0(3) ≥ 0 → pop      ▸ 1(0)
i=2  1(0) < 1 → keep     ▸ 1(0) 2(1)
i=3  2(1) < 8 → keep     ▸ 1(0) 2(1) 3(8)
i=4  3(8) ≥ 2 → pop      ▸ 1(0) 2(1) 4(2)          emit 0
i=5  4(2) < 4 → keep     ▸ 1(0) 2(1) 4(2) 5(4)     emit 0
i=6  front 1 ≤ 6−5,
     evict the front     ▸ 2(1) 4(2) 5(4) 6(7)     emit 1
i=7  6(7) ≥ 6 → pop,
     front 2 ≤ 7−5       ▸ 4(2) 5(4) 7(6)          emit 2

answer = 0 ⊕ 0 ⊕ 1 ⊕ 2 = 3
```

**Steps, per index `i`.**

1. **Pop the back** while its value is `≥ v[i]`. Those indices are
   dominated (section 2) and are gone for good.
2. **Push `i`** at the back. Values stay strictly increasing.
3. **Pop the front** if its index is `≤ i − k` — it has slid out of the
   window. At most one front pop is ever needed per step, because only
   one index leaves per step.
4. If `i ≥ k − 1`, the window is full: `v[dq[head]]` is the minimum.

**Invariant.** `dq[head … tail]` holds exactly the indices in
`[i−k+1, i]` that are not dominated by a later index, in increasing
index order and strictly increasing value order — so `dq[head]` is the
window minimum.

**Why it is `O(n)`, not `O(n·k)`.** Each index is pushed once and
popped once. The inner `while` can run many times on one step, but the
total number of pops over the whole scan is at most `n`. Amortized
`O(1)` per element, exactly like an `ArrayList` resize argument.

**Sizing the array.** Use `int[n]`, not `int[k]`. `head` and `tail`
only ever move forward, so the live slice walks across the buffer; on a
strictly increasing array the deque genuinely holds all `n` indices.
40 MB for `v` plus 40 MB for `dq` is 80 MB — comfortable in 512 MB.

---

## 5. Java solution

```java
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.StringTokenizer;

public class Main {

    public static void main(String[] args) throws IOException {
        BufferedReader br = new BufferedReader(
                new InputStreamReader(System.in));
        StringTokenizer st = new StringTokenizer(br.readLine());
        int n = Integer.parseInt(st.nextToken());
        int k = Integer.parseInt(st.nextToken());
        st = new StringTokenizer(br.readLine());
        long x = Long.parseLong(st.nextToken());
        long a = Long.parseLong(st.nextToken());
        long b = Long.parseLong(st.nextToken());
        long c = Long.parseLong(st.nextToken());

        int[] v = new int[n];
        long cur = x;                 // x1 = x, NOT x mod c
        v[0] = (int) cur;
        for (int i = 1; i < n; i++) {
            cur = (a * cur + b) % c;
            v[i] = (int) cur;
        }

        int[] dq = new int[n];   // indices; v[dq[..]] strictly rises
        int head = 0, tail = -1; // dq[head..tail] is the live deque
        int ans = 0;
        for (int i = 0; i < n; i++) {
            int val = v[i];
            // 1. anyone >= val can never be a future minimum
            while (tail >= head && v[dq[tail]] >= val) tail--;
            dq[++tail] = i;
            // 2. drop the front once it slides out of the window
            if (dq[head] <= i - k) head++;
            // 3. front is the minimum of v[i-k+1 .. i]
            if (i >= k - 1) ans ^= v[dq[head]];
        }
        System.out.println(ans);
    }
}
```

---

## 6. Complexity

| Approach | Time | Space | Verdict at `n = 10⁷` |
|---|---|---|---|
| Rescan each window | `O(n·k)` | `O(n)` | `2.5·10¹³` — TLE |
| `PriorityQueue<Integer>` | `O(n log k)` | `O(n)` | boxed — ~20 s, TLE |
| Sparse table | `O(n log n)` | `O(n log n)` | 900 MB — MLE |
| Monotonic deque | `O(n)` | `O(n)` = 80 MB | ~0.30 s — accepted |

---

## 7. Gotchas

- **Order matters: pop back, push, then pop front.** Popping the front
  before pushing looks equivalent and is not — after the push the
  deque can legitimately span `k + 1` indices for one instant, which is
  why the front check comes last and why `int[n]` sizing is safest.
- **`>=` not `>` in the back pop.** With `>` you keep duplicates. It is
  still *correct* for a minimum, but the deque grows and on an
  all-equal array of `10⁷` elements you do `n` extra comparisons per
  window boundary. Use `>=` and keep it strictly increasing.
- **`dq` must be `int[n]`.** `int[k]` overflows the moment `head`
  advances, because this is a ring-free buffer — a silent
  `ArrayIndexOutOfBounds` only on the big tests.
- **`ans` may stay `int`.** Values are `< 10⁹ < 2³⁰` and XOR never
  grows a number past its widest input, so no overflow is possible.
  The *sum* in problem 01 was the one that needed `long`.
- **`x₁ = x`, unreduced.** Same trap as problem 01: the sample has
  `x < c` so a wrongly modded seed still prints `3`.
- **`k = n` and `k = 1` both occur.** The code needs no special case,
  but check them by hand before submitting.

---

## 8. Interview angle

- This is LC 239 word for word, and it is the single most asked
  sliding-window question above the easy tier. The interviewer wants
  two sentences: *"a later smaller element makes every earlier larger
  one dead"* and *"each index is pushed once and popped once, so it is
  amortized `O(1)`."* Say both unprompted.
- **Expected follow-up:** "prove the amortized bound." Count pushes:
  exactly `n`. Every pop removes something that was pushed, so pops
  `≤ n`. Total work `≤ 2n` regardless of how the `while` clumps.
- **Second follow-up:** "now support arbitrary `[l, r]` queries, not a
  fixed `k`." The deque dies; you move to a sparse table (`O(1)` query,
  `O(n log n)` memory) or a segment tree. Naming the memory blow-up at
  `n = 10⁷` is what separates a senior answer from a textbook one.
- **Transfers to** LC 239 Sliding Window Maximum, LC 862 Shortest
  Subarray with Sum at Least K (monotonic deque over prefix sums), LC
  1696 Jump Game VI (deque as a DP optimiser), and LC 84 Largest
  Rectangle in Histogram (same domination argument, stack instead of
  deque).
