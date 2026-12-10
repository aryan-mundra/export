# Compare with the old page

How the new app was checked against the page the backend used to serve. Both front ends talk to **the same backend**,
so every difference comes from the front end.

1. Run the backend on `http://localhost:8082` (a MAKER `maker` and an APPROVER `approver`; see `seed-via-api.js` for the
   passwords it expects, or edit them there).
2. Put demo-like data in it through the API only: `node seed-via-api.js http://localhost:8082 lists`, then
   `node seed-via-api.js http://localhost:8082 version1`; change a few source rows; then
   `node seed-via-api.js http://localhost:8082 version2`.
3. Serve the old page's files (from the old repository, `src/main/resources/static`) with `/api` sent to the backend:
   `node old-ui.js <old static folder> 4300 8082`.
4. Run this app: `npm start` (port 4200).
5. `npm install`, then:
   * `node compare.js shots normalize`: the same 28 screens in both, at 1440×900 and 390×844, compared pixel by pixel
     (pixelmatch). Output: `shots/old`, `shots/new`, `shots/diff`, `shots/report.json`. `normalize` hides the old
     sidebar's Database block, a planned difference.
   * `node textcompare.js texts normalize`: the same screens, compared as rendered text plus every element's tag,
     attributes, classes and live form state.
