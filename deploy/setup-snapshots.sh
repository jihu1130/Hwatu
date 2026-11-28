#!/usr/bin/env bash
# 서버 디스크(EBS) 자동 스냅샷: AWS Data Lifecycle Manager로 매일 한 번 찍고 7개를 남긴다.
# 서버가 통째로 망가져도 이 스냅샷으로 디스크(계정·머니·기록 DB와 앱 백업 zip 포함)를 되살릴 수 있다.
# 내 PC에서 AWS CLI로 한 번만 실행한다. 다시 실행해도 이미 있으면 건너뛴다.
#   bash deploy/setup-snapshots.sh
# 요금: 스냅샷은 바뀐 부분만 쌓여서 이 서버 크기면 한 달에 몇백 원 수준 (GB·월 약 $0.05)
set -euo pipefail

REGION=ap-northeast-2
INSTANCE_ID=i-080a534807866ac34
TAG_KEY=hwatu-backup
TAG_VALUE=daily
# UTC 20:00 = 한국 시간 새벽 5시 (앱이 새벽 4시 30분에 DB zip을 뜬 뒤)
SNAP_TIME_UTC=20:00
KEEP=7

VOL=$(aws ec2 describe-instances --region "$REGION" --instance-ids "$INSTANCE_ID" \
  --query 'Reservations[0].Instances[0].BlockDeviceMappings[0].Ebs.VolumeId' --output text)
echo "디스크: $VOL"
aws ec2 create-tags --region "$REGION" --resources "$VOL" --tags "Key=$TAG_KEY,Value=$TAG_VALUE"

ROLE_ARN=$(aws iam get-role --role-name AWSDataLifecycleManagerDefaultRole --query Role.Arn --output text 2>/dev/null || true)
if [ -z "$ROLE_ARN" ] || [ "$ROLE_ARN" = "None" ]; then
  echo "DLM 기본 역할 만들기"
  aws dlm create-default-role --region "$REGION" --resource-type snapshot >/dev/null
  ROLE_ARN=$(aws iam get-role --role-name AWSDataLifecycleManagerDefaultRole --query Role.Arn --output text)
fi

EXIST=$(aws dlm get-lifecycle-policies --region "$REGION" --target-tags "$TAG_KEY=$TAG_VALUE" \
  --query 'Policies[0].PolicyId' --output text 2>/dev/null || echo None)
if [ -n "$EXIST" ] && [ "$EXIST" != "None" ]; then
  echo "이미 있는 정책: $EXIST (건너뜀)"
  exit 0
fi

POLICY=$(cat <<JSON
{
  "PolicyType": "EBS_SNAPSHOT_MANAGEMENT",
  "ResourceTypes": ["VOLUME"],
  "TargetTags": [{"Key": "$TAG_KEY", "Value": "$TAG_VALUE"}],
  "Schedules": [{
    "Name": "hwatu-daily-$KEEP",
    "CreateRule": {"Interval": 24, "IntervalUnit": "HOURS", "Times": ["$SNAP_TIME_UTC"]},
    "RetainRule": {"Count": $KEEP},
    "TagsToAdd": [{"Key": "app", "Value": "hwatu"}],
    "CopyTags": true
  }]
}
JSON
)
ID=$(aws dlm create-lifecycle-policy --region "$REGION" --execution-role-arn "$ROLE_ARN" \
  --description "hwatu daily EBS snapshot" --state ENABLED --policy-details "$POLICY" --query PolicyId --output text)
echo "만든 정책: $ID (매일 한국 시간 05:00, ${KEEP}개 보관)"
