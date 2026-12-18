# 0055. Android 캐릭터 툰 재질은 미리 컴파일하고 외곽선은 두 번째 인스턴스로 그린다

- 상태: 채택
- 날짜: 2026-12-18

## 배경
ADR 0050 대로 Android 캐릭터의 MToon 툰 셰이딩, 외곽선, 머리카락 물리(springBone)는 직접 짠다. iOS 는 VRMKit 이 셋을 모두 한다(#343). Filament 의 gltfio 기본 재질은 그늘과 외곽선이 없고, gltfio 는 springBone 을 모른다.

## 후보
재질
1. matc 로 `.filamat` 을 미리 만들어 저장소에 넣는다
2. filamat-android 로 앱이 켜질 때 재질을 컴파일한다
3. gltfio 기본 재질을 그대로 두고 그늘을 텍스처로 굽는다

외곽선
1. 같은 에셋을 인스턴스 둘로 만들고 두 번째를 법선 방향으로 부풀려 뒷면만 그린다(inverted hull)
2. 화면 공간 경계선 후처리
3. 모델을 한 번 더 읽어 따로 둔다

springBone
1. 공통 Kotlin 으로 VRMC_springBone 명세의 알고리즘을 옮긴다
2. Filament 나 네이티브 물리 엔진을 붙인다

## 결정
- 재질은 1번. `ui/avatar/materials/*.mat` 을 `scripts/avatar/build_materials.sh` 가 matc 로 컴파일해 `ui/avatar/src/androidMain/assets/materials/` 에 둔다. 재질은 `flipUV: false` 로 둔다. gltfio 가 UV 를 이미 바꿔 넣기 때문이다
- 툰 재질은 gltfio 의 `MaterialProvider` 로 모든 glTF 재질에 쓴다. gltfio 가 기본색과 텍스처를 채우고, 재질 이름으로 찾은 MToon 값(shadeColor, shadingToony, shadingShift)은 우리가 채운다
- 외곽선은 1번. `createInstancedAsset` 으로 인스턴스 둘을 만들면 메시는 나눠 쓰고, 두 번째 인스턴스의 재질만 외곽선 재질로 바꾼다. 뼈와 모프는 매 프레임 첫 인스턴스를 따라 맞춘다
- springBone 은 1번. `SpringJoint` 를 commonMain 에 두고 commonTest 로 검사한다. Filament 뼈에 거는 일만 androidMain 의 `SpringRig` 가 한다

## 이유
- 앱이 켜질 때 컴파일하면 filamat-android 가 ABI 마다 수 MB 를 더하고 첫 화면이 늦다. 미리 컴파일한 재질 둘은 합쳐 60KB 이다
- 후처리 외곽선은 Filament 가 사용자 후처리 패스를 열어 두지 않아 렌더 타깃을 따로 짜야 한다. 인스턴스 하나 더 두는 쪽이 코드가 가장 적다(ADR 0024). 모델을 다시 읽으면 메시와 텍스처 메모리가 두 배가 된다
- springBone 명세의 알고리즘은 마디마다 관성, 원래 방향 복원, 중력, 길이 유지, 충돌체 밀어내기뿐이라 100줄 남짓이다. 물리 엔진은 이보다 무겁고, 공통 코드에 두면 호스트 테스트로 바로 검사한다

## 영향
- Filament 를 올리면 `build_materials.sh` 를 다시 돌려야 한다. 재질 파일은 Filament 버전에 묶여 있다
- 그리는 삼각형이 두 배다. 외곽선이 없는 재질은 색과 깊이를 쓰지 않는 인스턴스로 두어 화면에는 영향이 없다
- MToon 의 림 라이트, matcap, 외곽선 두께 마스크 텍스처, 화면 단위 외곽선 두께, shadeMultiplyTexture 는 아직 옮기지 않았다. 지금 모델은 이것 없이도 iOS 와 비슷하게 보인다
- springBone 의 center 공간은 다루지 않는다. 캐릭터가 자리에서 걷지 않으므로 지금은 필요 없다
