#!/usr/bin/env bash
# 블루-그린 전환. 새 색을 띄우고 헬스가 통과한 뒤에만 트래픽을 옮긴다.
#
#   ./switch.sh <새 이미지 태그>
#
# 실패하면 트래픽을 옮기지 않고 그대로 둔다 — 기존 색이 계속 서비스한다.
set -euo pipefail

cd "$(dirname "$0")"

NEW_TAG="${1:?사용법: ./switch.sh <이미지 태그>}"
ENV_FILE=".env"
[ -f "$ENV_FILE" ] || { echo "$ENV_FILE 가 없다. .env.example 을 복사해 채워라." >&2; exit 1; }

# shellcheck disable=SC1090
set -a; source "$ENV_FILE"; set +a

CURRENT="${ACTIVE_UPSTREAM:-mock-pg-blue}"
if [ "$CURRENT" = "mock-pg-blue" ]; then
    TARGET="mock-pg-green"; TAG_VAR="IMAGE_TAG_GREEN"
else
    TARGET="mock-pg-blue";  TAG_VAR="IMAGE_TAG_BLUE"
fi

echo "현재: $CURRENT → 대상: $TARGET (태그 $NEW_TAG)"

# 대상 색의 태그만 갱신한다. 현재 색은 건드리지 않는다 — 롤백 지점이다.
sed -i.bak "s|^${TAG_VAR}=.*|${TAG_VAR}=${NEW_TAG}|" "$ENV_FILE" && rm -f "${ENV_FILE}.bak"

docker compose pull "$TARGET"
docker compose up -d --no-deps "$TARGET"

echo "헬스 대기..."
for i in $(seq 1 40); do
    status=$(docker inspect --format '{{.State.Health.Status}}' "$TARGET" 2>/dev/null || echo starting)
    if [ "$status" = "healthy" ]; then
        echo "$TARGET 준비 완료 (${i}회 확인)"
        break
    fi
    if [ "$i" = "40" ]; then
        echo "헬스 실패 — 트래픽을 옮기지 않는다. $CURRENT 가 계속 서비스한다." >&2
        docker compose logs --tail 50 "$TARGET" >&2
        exit 1
    fi
    sleep 3
done

# 여기서부터가 실제 전환이다
sed -i.bak "s|^ACTIVE_UPSTREAM=.*|ACTIVE_UPSTREAM=${TARGET}|" "$ENV_FILE" && rm -f "${ENV_FILE}.bak"
docker compose up -d --no-deps --force-recreate proxy

echo "전환 완료: $TARGET 이 트래픽을 받는다."
echo "이전 색($CURRENT)은 롤백을 위해 남겨둔다. 정리하려면: docker compose stop $CURRENT"
