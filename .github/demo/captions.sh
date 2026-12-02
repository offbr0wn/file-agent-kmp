#!/usr/bin/env bash
# Burns the step captions (from out/marks.txt) into the recording -> out/file-agent-background-transfer.mp4
set -x
cd out || exit 0
[ -f raw.mp4 ] || { echo "No recording"; exit 0; }
FONT=/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf
F=""
mapfile -t L < marks.txt
for i in "${!L[@]}"; do
  read -r ms text <<< "${L[$i]}"
  [ "$text" = end ] && continue
  next=$(echo "${L[$((i+1))]:-999999}" | cut -d' ' -f1)
  s=$(awk "BEGIN{print $ms/1000}"); e=$(awk "BEGIN{print $next/1000}")
  t=$(echo "$text" | sed "s/:/\\\\:/g; s/'/’/g; s/,/\\\\,/g")
  F="$F,drawtext=fontfile=$FONT:text='$t':fontsize=42:fontcolor=white:box=1:boxcolor=black@0.7:boxborderw=24:x=(w-text_w)/2:y=h-220:enable='between(t,$s,$e)'"
done
ffmpeg -y -i raw.mp4 -vf "scale=720:-2${F}" -c:v libx264 -pix_fmt yuv420p -movflags +faststart file-agent-background-transfer.mp4
