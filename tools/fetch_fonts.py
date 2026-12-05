"""Fetch pristine OFL fonts into an input directory for compact_chinese_fonts.py."""
import argparse
import concurrent.futures
import hashlib
import json
import shutil
from pathlib import Path
import urllib.request

FONTS = [
    ('noto_sans_sc', 'https://raw.githubusercontent.com/google/fonts/main/ofl/notosanssc/NotoSansSC%5Bwght%5D.ttf', 'https://raw.githubusercontent.com/google/fonts/main/ofl/notosanssc/OFL.txt'),
    ('wenkai_lite', 'https://raw.githubusercontent.com/lxgw/LxgwWenKai-Lite/main/fonts/TTF/LXGWWenKaiLite-Regular.ttf', 'https://raw.githubusercontent.com/lxgw/LxgwWenKai-Lite/main/OFL.txt'),
    ('zcool_xiaowei', 'https://raw.githubusercontent.com/google/fonts/main/ofl/zcoolxiaowei/ZCOOLXiaoWei-Regular.ttf', 'https://raw.githubusercontent.com/google/fonts/main/ofl/zcoolxiaowei/OFL.txt'),
    ('inter', 'https://raw.githubusercontent.com/google/fonts/main/ofl/inter/Inter%5Bopsz%2Cwght%5D.ttf', 'https://raw.githubusercontent.com/google/fonts/main/ofl/inter/OFL.txt'),
    ('lora', 'https://raw.githubusercontent.com/google/fonts/main/ofl/lora/Lora%5Bwght%5D.ttf', 'https://raw.githubusercontent.com/google/fonts/main/ofl/lora/OFL.txt'),
]

def download(item, output_dir):
    name, url, license_url = item
    font_path = output_dir / (name + '.ttf')
    license_path = output_dir / (name + '.txt')
    for source, target in [(url, font_path), (license_url, license_path)]:
        target.parent.mkdir(parents=True, exist_ok=True)
        if not target.exists():
            request = urllib.request.Request(source, headers={'User-Agent': 'HydrogenTieba-font-build'})
            with urllib.request.urlopen(request, timeout=60) as response:
                data = response.read(32 * 1024 * 1024)
            if target == font_path and data[:4] not in (b'\x00\x01\x00\x00', b'OTTO'):
                raise ValueError('Invalid font response: ' + name)
            if target == license_path and b'SIL OPEN FONT LICENSE' not in data.upper():
                raise ValueError('Missing OFL license: ' + name)
            target.write_bytes(data)
    return dict(name=name, source=url, license_source=license_url, bytes=font_path.stat().st_size,
                sha256=hashlib.sha256(font_path.read_bytes()).hexdigest())

def source_han_serif(source, output_dir):
    name = 'source_han_serif_sc'
    source_label = 'User-supplied SourceHanSerifSC-VF.ttf (version 2.001; unchanged)'
    expected_hash = '78b3620b612554d6811ede71614ea100e5af4cd7a4ca26c570704061f8b176a9'
    license_url = 'https://raw.githubusercontent.com/adobe-fonts/source-han-serif/2.001R/LICENSE.txt'
    font_path = output_dir / (name + '.ttf')
    license_path = output_dir / (name + '.txt')
    candidate = source if source is not None else font_path
    if not candidate.is_file():
        raise ValueError('Provide the original SourceHanSerifSC-VF.ttf with --source-han-serif.')
    digest = hashlib.sha256(candidate.read_bytes()).hexdigest()
    if digest != expected_hash:
        raise ValueError('SourceHanSerifSC-VF.ttf does not match the original project asset.')
    if candidate.resolve() != font_path.resolve():
        font_path.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(candidate, font_path)
    if not license_path.exists():
        with urllib.request.urlopen(license_url, timeout=60) as response:
            notice = response.read(64 * 1024).decode('utf-8-sig')
        if 'SIL OPEN FONT LICENSE' not in notice.upper():
            raise ValueError('Missing OFL license: ' + name)
        attribution = "Copyright 2017-2022 Adobe (http://www.adobe.com/), with Reserved Font Name 'Source'."
        license_path.parent.mkdir(parents=True, exist_ok=True)
        license_path.write_text(attribution + '\n\n' + notice, encoding='utf-8', newline='\n')
    return dict(name=name, source=source_label, license_source=license_url, bytes=font_path.stat().st_size, sha256=digest)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--source-han-serif', type=Path, help='Original SourceHanSerifSC-VF.ttf, if not already vendored.')
    parser.add_argument('--output-dir', type=Path, required=True, help='Directory for original fonts and their licenses.')
    args = parser.parse_args()
    output_dir = args.output_dir.resolve()
    release_assets = Path(__file__).resolve().parents[1] / 'app/src/main'
    if output_dir == release_assets or output_dir.is_relative_to(release_assets):
        parser.error('Use an input directory outside app/src/main.')
    serif = source_han_serif(args.source_han_serif, output_dir)
    with concurrent.futures.ThreadPoolExecutor(max_workers=3) as pool:
        records = list(pool.map(lambda item: download(item, output_dir), FONTS))
    records.append(serif)
    output = json.dumps(records, indent=2)
    (output_dir / 'provenance.json').write_text(output + '\n', encoding='utf-8', newline='\n')
    print(output)
