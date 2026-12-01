# Implementation Plan - Separate Database Record Per Serial Number in SMT Rejection Items

## Problem & Background

Currently, when posting SMT Rejection data for serialized items, all scanned serial numbers are concatenated into a single comma-separated string and inserted as one row into the `ve_smt_rejection_items` table.

The user wants to change this behavior: **If an item is serialized, store each serial number in a separate individual record/row in `ve_smt_rejection_items`**. If an item is non-serialized, store a single record with `serial_numbers` as `NULL`.

## User Review Required

> [!IMPORTANT]
> - For a serialized item with $N$ serial numbers, $N$ separate rows will be created in `ve_smt_rejection_items`, each containing the same item details (`item_code`, `item_name`, `rejection_qty`, etc.) but a single unique `serial_number`.
> - For non-serialized items, exactly 1 row will be created with `serial_numbers` as `NULL`.

## Open Questions

- None. The requirement is clear: 1 row per serial number for serialized items, 1 row for non-serialized items.

## Proposed Changes

### Database Posting Logic

#### [MODIFY] [smt_postapi.java](file:///C:/Users/VIROS/AndroidStudioProjects/MES/app/src/main/java/com/example/mes/api/smt/smt_postapi.java)

- Update the loop in `postSmtRequisitionData()` when inserting items into `ve_smt_rejection_items`:
  - If `item.isSerialized()` and `item.getSerialNumbers()` is not empty:
    - Iterate through each serial number in `item.getSerialNumbers()`.
    - Add a batch statement for each individual serial number so each gets its own row in `ve_smt_rejection_items`.
  - If `!item.isSerialized()`:
    - Insert a single row with `serial_numbers` as `NULL`.

## Verification Plan

### Automated Tests
- Build project using Gradle (`app:assembleDebug`) to ensure compilation success.

### Manual Verification
- Deploy and submit an SMT Rejection entry with serialized items and verify in SQL Server (`ve_smt_rejection_items`) that each serial number is stored in a separate record/row.
