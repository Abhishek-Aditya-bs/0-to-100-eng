# 18. Josephus Problem I

> **CSES 2162** · [Task page](https://cses.fi/problemset/task/2162)
> **Difficulty** ★★☆☆☆ · **Pattern** Queue simulation, rotate and drop
> **LeetCode cousin** Find the Winner of the Circular Game — LC 1823
> **Harness** FastIO required (2·10⁵ numbers of output)

## 1. The problem

Children `1 … n` stand in a circle. Starting from child `1`, every
**second** child is removed, going round and round, until the circle
is empty. Print the children in the order they leave.

**Input.** One line with a single integer `n`.

**Output.** `n` integers: the removal order.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| Output size | `n` integers, up to ~1.4 MB |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input:
7

Output:
2 4 6 1 5 3 7
```

First pass drops `2, 4, 6`. The circle is now `7 1 3 5` with the
count resuming after `6`, so `1` goes, then `5`, then `3`, and `7` is
last.

## 2. What is really being asked

**"Circle" is a lie your data structure does not have to believe.** A
circle traversed in one direction with removals is a **queue**: take
from the front, and when someone survives, send them to the back.
Wrapping around the circle is exactly the same motion as re-entering
a queue.

**Every step is then two dequeues.** The child at the front is
skipped — pop and push back. The next child is removed — pop and
print. Nothing is searched for, nothing is shifted, and the circle
never needs to be represented as a circle.

**The cost is fixed per child, so the whole thing is `O(n)`.** Each
removal does exactly one push and two pops, so there are `n` pushes on
top of the initial `n` and `2n` pops in total. That is the difference
between this problem and Josephus II: there the step is *k* and
skipping `k-1` children one at a time is `O(nk)`, which forces an
order-statistic tree. Here `k = 2` and a queue is enough.

## 3. Brute force

**The honest first idea.** Put `1 … n` in an `ArrayList` and remove by
index, advancing the index by two each time and wrapping with a
modulo.

**Cost.** Time `O(n²)`, space `O(n)`.

```
each ArrayList.remove(i) shifts ~n/2 elements on average
n = 2·10⁵  ⇒  2·10⁵ × 10⁵ = 2·10¹⁰ element moves
even at arraycopy speed (~10⁹/s)  ⇒  ~20 s  ⇒  TLE (limit 1.00 s)
```

`LinkedList` does not save you either: it removes in `O(1)` only if
you already hold the node, and `remove(int)` walks the list.

**The variant that secretly passes — know it, do not ship it.** Keep
a `boolean[] alive` and walk a pointer round the array skipping dead
slots. That looks quadratic but is not: the survivors roughly halve
each lap, so the pointer covers about `n` slots per lap over `log n`
laps — `O(n log n)`, around `3·10⁶` steps, which fits. It is correct
and fast enough. The queue is still better: it is `O(n)`, it has no
wraparound arithmetic, and it is far easier to argue is right under
interview pressure.

## 4. Optimal approach

Model the circle as a queue whose front is "the next child the count
lands on". Skip, then drop.

```
n = 7,  queue front on the left

 [1 2 3 4 5 6 7]   skip 1 → back,  drop 2     out: 2
 [3 4 5 6 7 1]     skip 3 → back,  drop 4     out: 2 4
 [5 6 7 1 3]       skip 5 → back,  drop 6     out: 2 4 6
 [7 1 3 5]         skip 7 → back,  drop 1     out: 2 4 6 1
 [3 5 7]           skip 3 → back,  drop 5     out: 2 4 6 1 5
 [7 3]             skip 7 → back,  drop 3     out: 2 4 6 1 5 3
 [7]               skip 7 → back,  drop 7     out: 2 4 6 1 5 3 7
```

**Read it as:** the wrap-around of the circle is performed by the
push, never by an index calculation.

- "skip → back" — the survivor rejoins at the tail, behind everyone
- the last line shows the degenerate case: one child is pushed and
  then immediately popped, which is correct — they are removed last

**The steps.**

1. Fill an `int[]` queue with `1 … n`; set `head = 0`, `tail = n`.
2. While `head < tail`: copy `q[head++]` to `q[tail++]` (the skip),
   then append `q[head++]` to the output (the removal).
3. Emit the collected numbers as one space-separated line.

**Invariant.** The slots `q[head … tail-1]` hold exactly the children
still in the circle, in the order the count will reach them, with the
front being the next child to be skipped.

**Why a plain array, not a ring buffer.** Every child is pushed once
at the start and at most once more when skipped, so at most `2n`
slots are ever written. Allocate `2n + 2` and the head and tail only
ever move forward — no modulo, no wraparound bug.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();

        // n initial pushes + at most n re-queues = 2n slots
        int[] q = new int[2 * n + 2];
        int head = 0, tail = 0;
        for (int i = 1; i <= n; i++) q[tail++] = i;

        StringBuilder out = new StringBuilder();
        while (head < tail) {
            q[tail++] = q[head++];   // survivor goes to the back
            out.append(q[head++]);   // the next one is removed
            out.append(head < tail ? ' ' : '\n');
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
            int v = 0;
            while (c >= '0') { v = v * 10 + c - '0'; c = read(); }
            return neg ? -v : v;
        }

        void print(Object o) { sb.append(o); }

        void flush() {
            System.out.print(sb);
            System.out.flush();
        }
    }
}
```

## 6. Complexity

| Approach | Time | Space | Verdict at n = 2·10⁵ |
|---|---|---|---|
| ArrayList remove(index) | `O(n²)` | `O(n)` | ~20 s, TLE |
| boolean[] + walking pointer | `O(n log n)` | `O(n)` | passes, fiddly |
| int[] queue | `O(n)` | `O(n)` | ~20 ms |

## 7. Gotchas

- **`ArrayDeque<Integer>` will cost you.** It is the idiomatic Java
  queue, but at `n = 2·10⁵` every push and pop boxes an `Integer`
  (toolkit trap 7). The `int[]` with two cursors is the same algorithm
  with none of the allocation.
- **Size the array `2n`, not `n`.** Each child can be written twice —
  once at setup and once when skipped. An `int[n]` overflows into an
  `ArrayIndexOutOfBoundsException` on the first wrap.
- **`n = 1` must print `1`.** The loop still runs: the single child is
  pushed to the back and immediately popped as the removal. Check
  this before submitting; the off-by-one variants of this loop all
  print nothing or loop forever on `n = 1`.
- **Do not `println` per child.** `2·10⁵` calls to `System.out` is
  toolkit trap 2 and is on its own enough to TLE. One
  `StringBuilder`, one flush.
- **The count starts at child 1 and removes child 2.** If your output
  starts with `1`, you skipped the skip. The first action is a push,
  not a pop-and-print.

## 8. Interview angle

- **What is probed:** can you recognise a queue behind a circle? The
  reframing — "wrapping around is the same as re-entering a queue" —
  is the one insight, and it is worth saying out loud before you write
  a line of code.
- **The follow-up:** "only tell me the last survivor." Now simulation
  is wasteful and the recurrence `J(1) = 0`,
  `J(m) = (J(m-1) + 2) mod m` gives it in `O(n)` — or, for `k = 2`,
  the closed form: write `n = 2ᵐ + l` with `0 ≤ l < 2ᵐ`, and the
  survivor is `2l + 1`. That is exactly LC 1823.
- **The second follow-up:** "now remove every `k`-th child." The queue
  degrades to `O(nk)` because each step performs `k-1` skips. That is
  problem 19 (Josephus II) and it needs a Fenwick tree used as an
  order-statistic structure.
- **Transfers to:** LC 1823, and the general "simulate with the right
  container" family — LC 622 (Design Circular Queue), LC 641, and any
  round-robin scheduling question.
