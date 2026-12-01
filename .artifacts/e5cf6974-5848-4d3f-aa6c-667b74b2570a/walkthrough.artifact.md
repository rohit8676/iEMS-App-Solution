# Walkthrough - Separate Database Record Per Serial Number in SMT Rejection Items

## Changes Made

### [smt_postapi.java](file:///C:/Users/VIROS/AndroidStudioProjects/MES/app/src/main/java/com/example/mes/api/smt/smt_postapi.java)
- Updated the batch insertion logic in `postSmtRequisitionData()` for `ve_smt_rejection_items`:
  - **Serialized Items**: Iterates through each scanned serial number and inserts an individual, separate record/row in `ve_smt_rejection_items` with its unique serial number.
  - **Non-Serialized Items**: Inserts a single record/row with `serial_numbers` set to `NULL`.

## Verification Results

### Automated Tests
- Gradle build (`app:assembleDebug`) finished successfully with zero errors.
