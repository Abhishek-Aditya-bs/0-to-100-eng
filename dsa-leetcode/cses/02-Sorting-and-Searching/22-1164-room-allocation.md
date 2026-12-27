# 22. Room Allocation

> **CSES 1164** · [Task page](https://cses.fi/problemset/task/1164)
> **Difficulty** ★★★☆☆ · **Pattern** Sweep by arrival, reuse pool
> **LeetCode cousin** Meeting Rooms II — LC 253
> **Harness** FastIO required

## 1. The problem

A hotel has `n` customers. Customer `i` arrives on day `aᵢ` and departs
on day `bᵢ`, holding the room on both days and every day between. Two
customers may share a room only if the first departs **strictly before**
the second arrives. Find the smallest number of rooms that serves
everybody, and print one valid assignment.

**Input.** First line `n`. Then `n` lines, each with `aᵢ` and `bᵢ`.

**Output.** First line `k`, the minimum number of rooms. Second line
`n` integers, each customer's room in `1…k`, **in input order**. Any
valid assignment is accepted.

| Quantity | Bound |
|---|---|
| `n` | `1 ≤ n ≤ 2·10⁵` |
| `aᵢ`, `bᵢ` | `1 ≤ aᵢ ≤ bᵢ ≤ 10⁹` |
| Time limit | 1.00 s |
| Memory limit | 512 MB |

**Example.**

```
Input:
3
1 2
2 4
4 4

Output:
2
1 2 1
```

Customers 1 and 2 collide on day 2, so they need different rooms.
Customer 3 holds only day 4; customer 1 left on day 2, so room 1 is
free again.

## 2. What is really being asked

**This is interval-graph colouring in a costume.** Vertices are
customers, edges join overlapping stays, "fewest rooms" is "fewest
colours". On general graphs that is NP-hard; on intervals it collapses
to one sweep.

**The answer is the maximum overlap.** All customers present on a given
day pairwise conflict, so they need that many distinct rooms — a lower
bound. The work is showing the bound is attainable and producing labels
that attain it.

**Operationally it is a resource-pool question.** Walk time forwards.
At each arrival you either hand out a room somebody has vacated or you
buy a new one. The only fact you need at that instant is the **earliest
departure among rooms in use** — one number.

## 3. Brute force

**The honest first idea.** Sort by arrival, and for each customer scan
every room opened so far for one whose occupant has already left:

```
for each customer i (sorted by arrival):
    for r in 1..rooms:
        if lastDeparture[r] < a[i]:  put i in r; break
    else: open a new room
```

**Cost.** Time `O(n·k)` where `k` is the answer, space `O(n)`.

```
n = 2·10⁵, worst case k = n  (every stay covers one common day)
inner scan ⇒ n²/2 = 2·10¹⁰ comparisons
Java does ~10⁸ simple ops/s  ⇒  ~200 s  ⇒  TLE (limit 1.00 s)
```

The fix is not a faster scan. Notice you only ever ask for the
**minimum** of `lastDeparture[]` — and a minimum can be maintained in
`O(log k)`, or, once you realise departures can be pre-sorted, in
amortised `O(1)`.

## 4. Optimal approach

Lay the sample on a day axis; `█` means the room is held.

```
                day: 1   2   3   4
  A = [1,2]          █   █   .   .
  B = [2,4]          .   █   █   █
  C = [4,4]          .   .   .   █
                     ───────────────
  customers present: 1   2   1   2    ⇒  max overlap = 2
```

**Read it as:** count lit bars per column; the tallest column is the
answer, since those stays pairwise conflict.

**Model 1 — the heap.** Sweep customers by arrival, keeping a min-heap
of `(departureDay, roomId)` for rooms in use. If the smallest departure
`d` satisfies `d < aᵢ`, pop and reuse that room; otherwise open a new
one. Push `(bᵢ, room)`. This is the LC 253 answer and it is what you
say out loud in an interview.

**Model 2 — kill the heap.** The heap only ever answers "has the
earliest departure passed `aᵢ` yet?" Departures are known up front, so
**sort them once** and walk a second pointer `j` over that list. Every
stay whose departure falls strictly below the current arrival has
vacated; push its room id onto a plain stack of free rooms. Two sorted
lists, two pointers, one stack — no heap, no boxing.

```
byStart:  (1,A)  (2,B)  (4,C)
byEnd:    (2,A)  (4,B)  (4,C)
           ▲ j

 k=0  start=1  2<1? no   free=[]      → new room 1   ans[A]=1
 k=1  start=2  2<2? no   free=[]      → new room 2   ans[B]=2
 k=2  start=4  2<4? yes  free=[1] j++ → pop 1        ans[C]=1
                         4<4? no                     rooms = 2
```

**The steps.**

1. Read stays; pack each as `(key << 32) | index` so the sort keeps the
   original index (toolkit §4.2).
2. Sort one copy by arrival, another by departure.
3. Sweep arrivals. Before serving arrival `s`, advance `j` while
   `end(byE[j]) < s`, pushing `ans[idx]` of each onto the free stack.
4. Take a free room if the stack is non-empty, else `++rooms`.
5. Print `rooms`, then `ans` in original index order.

**Invariant.** When arrival `k` is served, the free stack holds exactly
the rooms whose occupants departed strictly before day `s`, and `rooms`
is the largest number of the first `k` stays sharing one day.

**Why step 3 is safe.** If `end(byE[j]) < s`, then that customer's
arrival is `≤` its departure `< s`, so it sorts strictly earlier by
arrival and has already been assigned. `ans[...]` is never read before
it is written.

**Why greedy is optimal — the exchange argument.** Suppose greedy opens
room `r` for customer `i`. It does so only because no room was free,
i.e. each of the `r−1` open rooms holds a customer with departure
`≥ aᵢ`. Each was processed earlier, so each has arrival `≤ aᵢ`. Those
`r−1` customers plus `i` are all present on day `aᵢ`: `r` pairwise
conflicting stays. Any correct schedule needs `r` rooms for that day
alone, so greedy never exceeds the optimum, and it never uses fewer
than the rooms it counted. Greedy output = max overlap = optimum. ∎

**The detail that is easy to get wrong:** the test is `d < aᵢ`, not
`d ≤ aᵢ`. The departure day is still occupied.

## 5. Java solution

```java
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

public class Main {

    public static void main(String[] args) throws IOException {
        FastIO io = new FastIO();
        int n = io.nextInt();
        long[] byS = new long[n];
        long[] byE = new long[n];
        for (int i = 0; i < n; i++) {
            int a = io.nextInt();
            int b = io.nextInt();
            // day in high 32 bits, index in low 32 bits
            byS[i] = ((long) a << 32) | i;
            byE[i] = ((long) b << 32) | i;
        }
        Arrays.sort(byS);
        Arrays.sort(byE);

        int[] ans = new int[n];
        int[] free = new int[n];   // stack of vacant room ids
        int top = 0, j = 0, rooms = 0;

        for (int k = 0; k < n; k++) {
            int start = (int) (byS[k] >>> 32);
            int idx = (int) byS[k];
            // strict <: the departure day is still occupied
            while (j < n && (int) (byE[j] >>> 32) < start) {
                free[top++] = ans[(int) byE[j++]];
            }
            ans[idx] = top > 0 ? free[--top] : ++rooms;
        }

        io.println(rooms);
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < n; i++) {
            out.append(ans[i]);
            out.append(i + 1 < n ? ' ' : '\n');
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

        void print(Object o)   { sb.append(o); }
        void println(Object o) { sb.append(o).append('\n'); }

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
| Scan all rooms per arrival | `O(n·k)` | `O(n)` | ~200 s, TLE |
| Sort + `PriorityQueue<Long>` | `O(n log n)` | `O(n)` | AC, boxes 4·10⁵ |
| Two sorts + free stack | `O(n log n)` | `O(n)` | ~0.15 s, clean AC |

## 7. Gotchas

- **`d ≤ aᵢ` instead of `d < aᵢ`** puts two customers who overlap on
  exactly one day in one room. The sample catches it: customers 2 and 3
  both touch day 4, so `≤` prints `1 1 1` and fails.
- **Printing in sorted order, not input order.** After sorting you no
  longer know who is who. Pack the index into the low 32 bits and write
  into `ans[idx]`.
- **`(int) a << 32` is not `(long) a << 32`.** Shifting an `int` by 32
  is a no-op in Java — the shift count is taken mod 32 — so you
  silently get `a | i`. Cast to `long` *before* shifting.
- **`PriorityQueue<Long>` is trap 7 and `println` per customer is trap
  2.** Both squeak through at `2·10⁵` and both are TLEs at `10⁶`.
- **`free` never overflows:** at most `n` rooms are ever opened and a
  room is pushed at most once per departure, so `top ≤ n`. Sizing the
  stack at `n` is exact, not optimistic.

## 8. Interview angle

- **What is probed:** do you reach for a heap the moment the question
  becomes "what frees up earliest?" Saying "minimum rooms = maximum
  overlap" earns the point; proving greedy attains it with the exchange
  argument in §4 earns the hire. Write the heap on the whiteboard —
  the free-stack refinement is the follow-up, not the opener.
- **The follow-up they always ask:** "you only need `k`, not the
  assignment — drop the heap." Emit `+1` at each `aᵢ` and `−1` at each
  `bᵢ + 1`, sort the `2n` events, take the running maximum. Pure sweep
  line, no assignment bookkeeping.
- **The harder follow-up:** "rooms have capacities / customers have
  preferences." That breaks the interval structure and becomes bipartite
  matching or flow — knowing *where* the easy greedy stops is the senior
  signal.
- **Transfers to:** LC 253 Meeting Rooms II (identical), LC 1094 Car
  Pooling (count-only sweep), LC 1834 Single-Threaded CPU and LC 621
  Task Scheduler (same earliest-available-resource shape).
