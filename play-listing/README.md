# Play Store listing

The text of the Google Play store listing (default language, en-GB).

- `title.txt` (30 characters max)
- `short_description.txt` (80 max)
- `full_description.txt` (4,000 max, `<b>` tags show as bold)
- `video.txt` (optional): a YouTube link for the promo video
- `images/phoneScreenshots/` (2 to 8, sent in file name order) and `images/featureGraphic/` (one 1024 × 500 image)

When a change to these files lands on `main`, the "Play listing" workflow sends it to Google Play for review.
It never cancels a review that is already running. If an app update is in review, the workflow stops with a message
and can be started again from the Actions tab once that review is done.
