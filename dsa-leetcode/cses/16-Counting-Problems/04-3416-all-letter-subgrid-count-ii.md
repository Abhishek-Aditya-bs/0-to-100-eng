# 04. All Letter Subgrid Count II

> **CSES 3416** · [Task page](https://cses.fi/problemset/task/3416)
> **Difficulty** ★★★★★ · **Pattern** Row band + window-OR queue
> **LeetCode cousin** Count Subarrays Covering All Elements — the 1-D
> core is Minimum Window Substring (LC 76) turned into a counter
> **Harness** FastIO required

---

## 1. The problem

Given an `n × n` grid over the first `k` uppercase letters, count the
**rectangle** subgrids that contain every one of the `k` letters. Same
question as [03](03-3415-all-letter-subgrid-count-i.md), but the shape
is no longer square — and `n` drops from `3000` to `500`, which is the
statement telling you the intended complexity is cubic.

**Input.** First line: `n` and `k`. Then `n` lines of `n` letters.

**Output.** One integer.

**Constraints.**

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 500` |
| `k` | `1 ≤ k ≤ 26` |
| Rectangles in the grid | `(n(n+1)/2)² ≈ 1.57 · 10¹⁰` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input
5 3
ABBBC
BBBBC
BCAAA
AAAAA
AAAAA

Output
70
```

Against `15` for squares: dropping the square constraint multiplies the
count by nearly five, because tall thin and short wide windows now
qualify.

---

## 2. What is really being asked

**Fix the horizontal slab, and the problem becomes one-dimensional.**
Choose a top row and a bottom row. Squash every column of that slab
into a 26-bit mask of the letters it holds. A rectangle inside the slab
that touches both its top and bottom row is now just a **contiguous
range of columns**, and it is good exactly when the bitwise OR of those
masks is all-ones.

```
  columns →      c0   c1   c2   c3   c4
  slab rows      A    B    B    B    C
   top..bot      B    B    B    B    C
                 B    C    A    A    A
  masks         {AB} {BC} {AB} {AB} {AC}
```

**Read it as:** each column of the slab collapses to the set of letters
it contains; the rectangle is good iff the union over its columns is
the full alphabet of size `k`.

**Now count ranges, not rectangles.** For a fixed slab and a fixed
right column `r`, "the union of columns `l … r` is full" is monotone in
`l` going leftwards: if a window works, widening it still works. So the
good left endpoints are a prefix `0 … Lmax(r)`, and the count for that
`r` is `Lmax(r) + 1`. Two pointers, and `Lmax` never moves backwards as
`r` grows.

**The trap is the union itself.** OR is **idempotent and not
invertible**: you cannot "remove" the leaving column the way you
subtract from a running sum. That single fact is what makes this
problem hard, and section 4 is about paying for it in `O(1)` amortized
instead of `O(k)`.

---

## 3. Brute force

**The honest first idea.** Enumerate all four boundaries and take the
union. `O(n⁶)` naively; `O(n⁴)` if you extend one boundary at a time
and keep a running mask.

```
n⁴ = 500⁴ = 6.25 · 10¹⁰  ⇒  ~600 s  ⇒  TLE (limit 1.00 s)
```

**The obvious fix, and why it is still too slow.** Keep the slab and run
the classic "count windows containing all `k` distinct" two-pointer with
a counter array: `cnt[c]` = how many columns in the window hold letter
`c`, plus a `have` counter. Adding or removing a column means walking
its set bits.

The total bit work is the sum, over all `n²/2` slabs and all columns,
of the number of distinct letters in that column slice:

```
Σ over columns, over slabs, of distinct letters in the slice
  ≤ 500 · 125250 · 26 ≈ 1.6 · 10⁹   (and every column is pushed
                                      and popped, so double it)
```

**Read it as:** `125250` slabs, `500` columns each, up to `26` set bits
per column — three billion inner steps. Correct, and three seconds too
slow.

**Target.** `O(n³) = 6.25 · 10⁷` column steps, each `O(1)` amortized,
with no loop over letters anywhere in the hot path.

---

## 4. Optimal approach

**A queue that knows its own OR.** Build a FIFO from two stacks. The
back stack takes pushes and keeps one running OR of everything in it.
The front stack holds elements in reverse, each remembering the OR of
itself and everything below it — a *suffix* OR in queue order. When the
front runs dry, drain the back into it, recomputing those ORs on the
way. Every element is pushed once, transferred once and popped once, so
the amortized cost is `O(1)`.

```
   queue order:  oldest ──────────────► newest
   front stack (popped from here)   back stack (pushed here)
   ┌─────┬─────┬─────┐              ┌─────┬─────┐
   │ m2  │ m1  │ m0  │              │ m3  │ m4  │   backOr = m3|m4
   └─────┴─────┴─────┘              └─────┴─────┘
     ▲ top = oldest
   frontOr[t] = m0|m1|m2  (cumulative from the stack bottom up)

   whole window OR = frontOr[top] | backOr
   window minus its oldest = frontOr[top-1] | backOr   ← free peek
```

**The free peek is the point.** `frontOr[top-1]` is exactly the OR of
the window after dropping its oldest element, so the two-pointer can
ask "would this window still be full without its left column?" without
destroying anything and without touching a per-letter counter.

**Steps.**

1. For each `top` row, zero the column masks.
2. For each `bot ≥ top`, fold row `bot` into every column mask with one
   `OR` — the slab's masks are now current.
3. Reset the queue, set `l = 0`, and sweep `r` left to right: push
   `colMask[r]`, then advance `l` while the window minus its front is
   still full.
4. If the window is full, add `l + 1` to the answer.

**Worked by hand** on the sample slab `top = 0, bot = 2`, where
`FULL = {A,B,C}`:

```
col      0      1      2      3      4
mask   {AB}   {BC}   {AB}   {AB}   {AC}

r=0  window {AB}            not full          add 0
r=1  window {AB,BC} = FULL; drop c0 → {BC} no   add l+1 = 1
r=2  drop c0 → {BC,AB} FULL → l=1; drop c1
     → {AB} no.  window {BC,AB} FULL           add l+1 = 2
r=3  drop c1 → {AB,AB} no.  window FULL        add 2
r=4  drop c1 → FULL → l=2; drop c2 → FULL
     → l=3; drop c3 → {AC} no. window FULL     add 4
                                   slab total = 9
```

Spot-check `r = 4, l = 3`: columns 3–4 of rows 0–2 read `BC / BC / AA`,
which is all three letters; columns 4–4 read `C / C / A`, which is not.
The pointer stopped in exactly the right place.

**Invariant.** After the inner `while`, `l` is the largest left column
for which columns `l … r` of the slab cover all `k` letters, or `l = 0`
when no window ending at `r` covers them.

---

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    static int[] backVal, frontOr;
    static int backTop, frontTop, backOr;

    // move the back stack into the front stack, building suffix ORs
    static void transfer() {
        while (backTop > 0) {
            int v = backVal[--backTop];
            int below = frontTop > 0 ? frontOr[frontTop - 1] : 0;
            frontOr[frontTop++] = below | v;
        }
        backOr = 0;
    }

    // one slab: fold row `base` in, then two-pointer over columns
    static long sweep(byte[] g, int base, int n,
                      int[] colMask, int full) {
        backTop = 0; frontTop = 0; backOr = 0;
        int size = 0, l = 0;
        long res = 0;
        for (int r = 0; r < n; r++) {
            int m = colMask[r] | (1 << (g[base + r] - 'A'));
            colMask[r] = m;
            backVal[backTop++] = m;
            backOr |= m;
            size++;
            while (size > 0) {
                if (frontTop == 0) transfer();
                int rest = frontTop >= 2 ? frontOr[frontTop - 2] : 0;
                if ((rest | backOr) != full) break;   // keep front
                frontTop--; size--; l++;
            }
            int tot = frontTop > 0 ? frontOr[frontTop - 1] : 0;
            if ((tot | backOr) == full) res += l + 1;
        }
        return res;
    }

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        int k = io.nextInt();
        byte[] g = new byte[n * n];
        for (int i = 0; i < n; i++) io.nextRow(g, i * n, n);
        int full = (1 << k) - 1;
        int[] colMask = new int[n];
        backVal = new int[n + 1];
        frontOr = new int[n + 1];
        long ans = 0;
        for (int top = 0; top < n; top++) {
            Arrays.fill(colMask, 0);
            for (int bot = top; bot < n; bot++)
                ans += sweep(g, bot * n, n, colMask, full);
        }
        io.println(ans);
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

        void nextRow(byte[] dst, int off, int n) throws IOException {
            int c = read();
            while (c <= ' ') c = read();
            for (int i = 0; i < n; i++) {
                dst[off + i] = (byte) c;
                c = read();
            }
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

| Approach | Time | Space | Verdict at `n = 500` |
|---|---|---|---|
| All four boundaries | `O(n⁴)` | `O(n²)` | `6.3·10¹⁰` — TLE |
| Slab + per-letter counters | `O(n³ k)` | `O(n)` | `3·10⁹` — TLE |
| Slab + window-OR queue | `O(n³)` | `O(n²)` | `6.3·10⁷` — passes |

The `O(n²)` space is just the grid; the queue and the column masks are
`O(n)`.

---

## 7. Gotchas

- **`long` for the answer.** All-one-letter with `k = 1` gives every
  rectangle: `(500·501/2)² = 1.57 · 10¹⁰`, seven times past `int`.
- **OR cannot be undone.** The instinct to keep one running mask and
  clear the leaving column's bits is wrong whenever two columns share a
  letter. If you do not want the two-stack queue, you must keep
  `cnt[c]` per letter — and pay the `k` factor computed in section 3.
- **Reset the queue per slab, not per top row.** The column masks
  persist down the `bot` loop; the queue must not.
- **Never pop an empty queue.** The `size > 0` guard matters when
  `k = 1` and every column is already full, or the pointer runs past
  the right edge.
- **`colMask` is rebuilt per `top`, in `O(n)`.** Clearing it inside the
  `bot` loop instead turns the algorithm back into `O(n⁴)` — an easy
  slip that still gives the right answer.
- **Keep `1 << (g[i] - 'A')`, not `1 << letterIndex` via a map.** A
  `HashMap` lookup in a `6 · 10⁷`-iteration loop is trap 6.

---

## 8. Interview angle

- **The probe is "how do you slide a window under a non-invertible
  aggregate?"** Sums and XOR you can subtract; OR, AND, min, max and
  GCD you cannot. The two-stack queue is the general answer and it
  works for all of them — say that, because it is the transferable idea.
- **The follow-up is "why not a sparse table?"** Because the column
  masks change every time `bot` advances, so any static range structure
  would be rebuilt `n²` times.
- **The second follow-up is the slab trick itself**: reducing a 2-D
  counting problem to `n²/2` independent 1-D problems is the standard
  move for `n ≤ 500`, and the statement's drop from `3000` to `500` is
  the hint.
- **Transfers to** Minimum Window Substring (LC 76), Subarrays with K
  Different Integers (LC 992), Sliding Window Maximum (LC 239 — the
  same two-stack idea with `max`), and Maximal Rectangle (LC 85).

---

*Verified: compiled with `javac --release 11`, reproduces the official
sample (`70`), and agrees with an `O(n⁶)` brute force on 200 random
grids with `n ≤ 6`, `k ≤ 4`. The `k = 1` all-`A` grid at `n = 500`
returns `15687562500`, which is exactly `(500·501/2)²` — every
rectangle, as it must be.*
