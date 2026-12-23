"""Compare literal Spring controller routes with the OpenAPI paths in this repository.

Checks method/path parity only. It does not validate OpenAPI schemas or runtime behavior.
"""
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[2]
def route_shape(path):
    # Spring and OpenAPI may name the same path variable differently.
    return re.sub(r'\{[^}]+\}', '{}', path)


def main():
    source_routes = set()
    for controller in (ROOT / 'backend/src/main/java').rglob('*Controller.java'):
        source = controller.read_text(encoding='utf-8-sig')
        base = re.search(r'@RequestMapping\("([^"]+)"\)', source)
        if not base:
            continue
        mappings = re.findall(r'@(Get|Post|Put|Patch|Delete)Mapping(?:\("([^"]+)"\))?\s*\n', source)
        annotation_count = len(re.findall(r'@(Get|Post|Put|Patch|Delete)Mapping\b', source))
        if len(mappings) != annotation_count:
            raise ValueError(f'Unsupported mapping syntax in {controller.name}')
        for method, path in mappings:
            route = (method.lower(), route_shape(base[1].removeprefix('/api/v1') + path or '/'))
            if route in source_routes:
                raise ValueError(f'Duplicate controller route: {route}')
            source_routes.add(route)

    contract = (ROOT / 'contract/openapi.yaml').read_text(encoding='utf-8-sig')
    paths_section = re.search(r'^paths:\s*\n(.*?)(?=^\S|\Z)', contract, re.M | re.S)
    if not paths_section:
        raise ValueError('Missing OpenAPI paths')
    contract_routes = set()
    path = None
    for line in paths_section[1].splitlines():
        path_match = re.match(r'^  (/[^:]*):\s*(?:#.*)?$', line)
        method_match = re.match(r'^    (get|post|put|patch|delete|head|options):\s*(?:#.*)?$', line)
        if path_match:
            path = path_match[1]
        elif method_match:
            if path is None:
                raise ValueError('Method without path')
            contract_routes.add((method_match[1], route_shape(path)))
    if not source_routes or not contract_routes:
        raise ValueError('No routes found')
    missing = sorted(source_routes - contract_routes)
    extra = sorted(contract_routes - source_routes)
    if missing or extra:
        raise ValueError(f'Controller only: {missing}; OpenAPI only: {extra}')
    print(f'{len(source_routes)}/{len(contract_routes)} controller and OpenAPI routes match.')


if __name__ == '__main__':
    main()
