/*
Problem 81: Design Parking System  [Arrays & Hashing | Easy]
LeetCode: 1603 - https://leetcode.com/problems/design-parking-system/

--- PROBLEM STATEMENT ---
Design a parking system for a parking lot with three kinds of parking spaces: big,
medium, and small, with a fixed number of slots for each.

Implement the ParkingSystem class:
- ParkingSystem(int big, int medium, int small): initialize with the number of
  slots of each size.
- boolean addCar(int carType): carType is 1 (big), 2 (medium), or 3 (small). If
  there is an available slot of that type, park the car (decrement that count) and
  return true; otherwise return false.

Constraints:
- 0 <= big, medium, small <= 1000
- carType is 1, 2, or 3
- At most 1000 calls to addCar.

Example:
Input:  ParkingSystem(1,1,0); addCar(1); addCar(2); addCar(3); addCar(1)
Output: true, true, false, false
(big slot taken, medium slot taken, no small slot -> false, no big slot left -> false)

--- BRUTE FORCE (how I'd explain it in an interview - approach only, NO code) ---
There isn't really a "brute force" since this is a design problem -- but a clunky
version would use three separate named integer fields and a switch/if-else chain in
addCar to pick which counter to check and decrement. That works and is O(1) per
call, but the branching is repetitive and easy to mistype across the three cases.

--- OPTIMAL (how I'd explain it in an interview) ---
Store the three capacities in a small array indexed by carType (use a size-4 array
so carType maps directly to index 1/2/3, leaving index 0 unused). addCar then is a
single O(1) operation: if slots[carType] > 0, decrement and return true, else return
false. This collapses the three cases into one branch-free lookup and is clean and
constant time/space.
*/

class DesignParkingSystem {

    // slots[1]=big, slots[2]=medium, slots[3]=small; index 0 unused for direct mapping
    private final int[] slots = new int[4];

    public DesignParkingSystem(int big, int medium, int small) {
        slots[1] = big;
        slots[2] = medium;
        slots[3] = small;
    }

    public boolean addCar(int carType) {
        if (slots[carType] > 0) {     // a slot of this type is available
            slots[carType]--;         // occupy it
            return true;
        }
        return false;                 // full for this type
    }

    public static void main(String[] args) {
        DesignParkingSystem ps = new DesignParkingSystem(1, 1, 0);
        System.out.println(ps.addCar(1)); // true  (big: 1 -> 0)
        System.out.println(ps.addCar(2)); // true  (medium: 1 -> 0)
        System.out.println(ps.addCar(3)); // false (no small slots)
        System.out.println(ps.addCar(1)); // false (big already full)
    }
}

/* COMPLEXITY: Time O(1) per addCar, Space O(1).  TIPS/GOTCHAS: Index the count
   array by carType (size 4, ignore index 0) to avoid a switch statement. Decrement
   only after confirming a slot is free. */
