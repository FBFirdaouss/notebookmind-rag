import { useMemo } from 'react'

const WIDTH = 760
const HEIGHT = 520
const PADDING = 52

const TYPE_COLORS = {
  CONCEPT: '#2f3b8f',
  DEFINITION: '#0f766e',
  PERSON: '#b45309',
  ORGANIZATION: '#7c3aed',
  PLACE: '#15803d',
  EVENT: '#be123c',
  PROCESS: '#0369a1',
  TOOL: '#4b5563',
  OTHER: '#64748b',
}

function shortLabel(name) {
  if (!name) {
    return '?'
  }
  return name.length > 24 ? `${name.slice(0, 22).trimEnd()}…` : name
}

/**
 * Disposition deterministe : cercles concentriques, puis relaxation par forces.
 *
 * <p>Aucun aleatoire n'est utilise : deux appels avec les memes noeuds produisent la meme
 * image, ce qui rend l'exploration stable entre deux rafraichissements.</p>
 */
function layoutGraph(nodes, edges) {
  const centerX = WIDTH / 2
  const centerY = HEIGHT / 2

  if (nodes.length === 0) {
    return { positions: new Map(), links: [] }
  }
  if (nodes.length === 1) {
    return {
      positions: new Map([[nodes[0].id, { x: centerX, y: centerY, radius: 18 }]]),
      links: [],
    }
  }

  const degree = new Map(nodes.map((node) => [node.id, 0]))
  const indexById = new Map(nodes.map((node, index) => [node.id, index]))
  const links = []
  edges.forEach((edge) => {
    const source = indexById.get(edge.sourceId)
    const target = indexById.get(edge.targetId)
    if (source === undefined || target === undefined || source === target) {
      return
    }
    links.push({ source, target })
    degree.set(edge.sourceId, (degree.get(edge.sourceId) || 0) + 1)
    degree.set(edge.targetId, (degree.get(edge.targetId) || 0) + 1)
  })

  const points = nodes.map((node, index) => {
    const angle = (2 * Math.PI * index) / nodes.length - Math.PI / 2
    const ring = Math.min(WIDTH, HEIGHT) * 0.34
    return {
      x: centerX + ring * Math.cos(angle),
      y: centerY + ring * Math.sin(angle),
      vx: 0,
      vy: 0,
    }
  })

  const iterations = nodes.length > 24 ? 180 : 240
  for (let step = 0; step < iterations; step += 1) {
    const cooling = 1 - step / iterations

    for (let i = 0; i < points.length; i += 1) {
      for (let j = i + 1; j < points.length; j += 1) {
        let dx = points[j].x - points[i].x
        let dy = points[j].y - points[i].y
        let distanceSquared = dx * dx + dy * dy
        if (distanceSquared < 1) {
          dx = (i - j) * 0.5 + 0.1
          dy = (j - i) * 0.5 + 0.1
          distanceSquared = dx * dx + dy * dy
        }
        const distance = Math.sqrt(distanceSquared)
        const repulsion = (2600 * cooling) / distanceSquared
        const fx = (dx / distance) * repulsion
        const fy = (dy / distance) * repulsion
        points[i].vx -= fx
        points[i].vy -= fy
        points[j].vx += fx
        points[j].vy += fy
      }
    }

    links.forEach((link) => {
      const a = points[link.source]
      const b = points[link.target]
      const dx = b.x - a.x
      const dy = b.y - a.y
      const distance = Math.max(1, Math.sqrt(dx * dx + dy * dy))
      const target = 104
      const force = (distance - target) * 0.012
      const fx = (dx / distance) * force * distance
      const fy = (dy / distance) * force * distance
      a.vx += fx
      a.vy += fy
      b.vx -= fx
      b.vy -= fy
    })

    points.forEach((point) => {
      point.vx += (centerX - point.x) * 0.0025
      point.vy += (centerY - point.y) * 0.0025
      point.x += Math.max(-14, Math.min(14, point.vx))
      point.y += Math.max(-14, Math.min(14, point.vy))
      point.vx *= 0.82
      point.vy *= 0.82
      point.x = Math.max(PADDING, Math.min(WIDTH - PADDING, point.x))
      point.y = Math.max(PADDING, Math.min(HEIGHT - PADDING, point.y))
    })
  }

  const positions = new Map()
  nodes.forEach((node, index) => {
    positions.set(node.id, {
      ...points[index],
      radius: 10 + Math.min(8, (degree.get(node.id) || 0) * 1.1),
    })
  })
  return { positions, links }
}

export default function GraphCanvas({ nodes, edges, selectedId, onSelect }) {
  const { positions, links } = useMemo(() => layoutGraph(nodes, edges), [nodes, edges])

  const neighborIds = useMemo(() => {
    if (!selectedId) {
      return new Set()
    }
    const ids = new Set([selectedId])
    edges.forEach((edge) => {
      if (edge.sourceId === selectedId) {
        ids.add(edge.targetId)
      }
      if (edge.targetId === selectedId) {
        ids.add(edge.sourceId)
      }
    })
    return ids
  }, [edges, selectedId])

  if (nodes.length === 0) {
    return null
  }

  return (
    <div className="graph-canvas">
      <svg
        viewBox={`0 0 ${WIDTH} ${HEIGHT}`}
        role="img"
        aria-label="Graphe de connaissances du notebook"
      >
        <defs>
          <marker
            id="graph-arrow"
            viewBox="0 0 10 10"
            refX="9"
            refY="5"
            markerWidth="5"
            markerHeight="5"
            orient="auto-start-reverse"
          >
            <path d="M 0 0 L 10 5 L 0 10 z" fill="#c3c8d4" />
          </marker>
        </defs>

        <g className="graph-edges">
          {links.map((link, index) => {
            const sourceNode = nodes[link.source]
            const targetNode = nodes[link.target]
            const a = positions.get(sourceNode.id)
            const b = positions.get(targetNode.id)
            if (!a || !b) {
              return null
            }
            const highlighted =
              selectedId && (sourceNode.id === selectedId || targetNode.id === selectedId)
            return (
              <line
                key={`${sourceNode.id}-${targetNode.id}-${index}`}
                x1={a.x}
                y1={a.y}
                x2={b.x}
                y2={b.y}
                className={highlighted ? 'edge highlighted' : 'edge'}
                markerEnd="url(#graph-arrow)"
              />
            )
          })}
        </g>

        <g className="graph-nodes">
          {nodes.map((node) => {
            const point = positions.get(node.id)
            if (!point) {
              return null
            }
            const selected = node.id === selectedId
            const dimmed = selectedId && !neighborIds.has(node.id)
            return (
              <g
                key={node.id}
                className={`graph-node ${selected ? 'selected' : ''} ${
                  dimmed ? 'dimmed' : ''
                }`}
                transform={`translate(${point.x}, ${point.y})`}
                onClick={() => onSelect?.(node.id)}
                onKeyDown={(event) => {
                  if (event.key === 'Enter' || event.key === ' ') {
                    event.preventDefault()
                    onSelect?.(node.id)
                  }
                }}
                role="button"
                tabIndex={0}
                aria-label={`${node.name} (${node.type})`}
              >
                <circle
                  r={point.radius}
                  fill={TYPE_COLORS[node.type] || TYPE_COLORS.OTHER}
                />
                <text y={point.radius + 13} textAnchor="middle">
                  {shortLabel(node.name)}
                </text>
              </g>
            )
          })}
        </g>
      </svg>

      <ul className="graph-legend" aria-label="Legende des types d'entites">
        {Object.entries(TYPE_COLORS).map(([type, color]) => (
          <li key={type}>
            <span style={{ background: color }} aria-hidden="true" />
            {type}
          </li>
        ))}
      </ul>
    </div>
  )
}
