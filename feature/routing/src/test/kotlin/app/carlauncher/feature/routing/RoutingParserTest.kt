package app.carlauncher.feature.routing

import app.carlauncher.core.model.LatLon
import app.carlauncher.core.model.RouteOptions
import app.carlauncher.core.model.RouteRequest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Resposta gravada no formato Valhalla 3.9.2 (trip + alternate). */
private const val FIXTURE = """
{
  "trip": {
    "status": 0,
    "status_message": "Ok",
    "units": "kilometers",
    "language": "pt-BR",
    "locations": [],
    "legs": [
      {
        "maneuvers": [
          {"type": 1, "instruction": "Siga em frente", "time": 100.0, "length": 2.0,
           "begin_shape_index": 0, "end_shape_index": 10, "toll": false},
          {"type": 10, "instruction": "Vire à direita na Avenida Afonso Pena",
           "time": 500.0, "length": 10.5, "begin_shape_index": 10,
           "end_shape_index": 40, "toll": true}
        ],
        "shape": "vxr~d@fqpxrAn}@?n}@n}@n}@?",
        "summary": {"time": 600.0, "length": 12.5}
      }
    ],
    "summary": {"time": 900.0, "length": 12.5}
  },
  "alternate": [
    {
      "status": 0,
      "status_message": "Ok",
      "legs": [
        {
          "maneuvers": [
            {"type": 1, "instruction": "Siga pela rodovia", "time": 800.0,
             "length": 15.0, "begin_shape_index": 0, "end_shape_index": 4,
             "toll": false}
          ],
          "shape": "vxr~d@fqpxrAn}@?",
          "summary": {"time": 800.0, "length": 15.0}
        }
      ],
      "summary": {"time": 800.0, "length": 15.0}
    },
    {
      "status": 171,
      "status_message": "No path could be found for input"
    }
  ]
}
"""

private const val NO_PATH_FIXTURE = """
{"trip": {"status": 171, "status_message": "No path could be found for input"}}
"""

class RouteResponseParserTest {
    @Test
    fun `extrai rota principal e alternativa valida`() {
        val routes = RouteResponseParser.parse(FIXTURE)
        assertEquals(2, routes.size)
        assertEquals("alt-0", routes[0].id)
        assertEquals("alt-1", routes[1].id)
    }

    @Test
    fun `descarta alternativa com erro`() {
        val routes = RouteResponseParser.parse(FIXTURE)
        // A terceira alternativa (status 171) nao deve aparecer.
        assertTrue(routes.none { it.id == "alt-2" })
    }

    @Test
    fun `converte unidades e totais`() {
        val route = RouteResponseParser.parse(FIXTURE).first()
        assertEquals(12_500.0, route.distanceMeters, 0.001)
        assertEquals(900.0, route.durationSeconds, 0.001)
    }

    @Test
    fun `decodifica geometria polyline6`() {
        val route = RouteResponseParser.parse(FIXTURE).first()
        assertEquals(4, route.geometry.size)
        assertEquals(-19.9167, route.geometry[0].lat, 1e-4)
        assertEquals(-43.9345, route.geometry[0].lon, 1e-4)
    }

    @Test
    fun `mapeia manobras com indice e tipo`() {
        val route = RouteResponseParser.parse(FIXTURE).first()
        assertEquals(2, route.maneuvers.size)
        val first = route.maneuvers[0]
        assertEquals("Siga em frente", first.instruction)
        assertEquals(0, first.geometryIndex)
        assertEquals(2000.0, first.lengthMeters, 0.001)
        assertEquals("depart", first.type)
        val second = route.maneuvers[1]
        assertEquals(10, second.geometryIndex)
        assertEquals("turn", second.type)
        assertEquals(10_500.0, second.lengthMeters, 0.001)
    }

    @Test
    fun `marca pedagio quando manobra tem toll`() {
        val route = RouteResponseParser.parse(FIXTURE).first()
        assertTrue(route.hasToll)
        val alt = RouteResponseParser.parse(FIXTURE)[1]
        assertFalse(alt.hasToll)
    }

    @Test(expected = app.carlauncher.core.model.RoutingException::class)
    fun `status de erro lanca RoutingException`() {
        RouteResponseParser.parse(NO_PATH_FIXTURE)
    }

    @Test(expected = app.carlauncher.core.model.RoutingException::class)
    fun `resposta vazia lanca RoutingException`() {
        RouteResponseParser.parse("{}")
    }
}

class ValhallaRequestFactoryTest {
    private val request =
        RouteRequest(
            origin = LatLon(-19.9167, -43.9345),
            destination = LatLon(-19.9200, -43.9400),
        )

    @Test
    fun `monta requisicao padrao com pt-BR km e polyline6`() {
        val json = JSONObject(ValhallaRequestFactory.build(request))
        assertEquals("auto", json.getString("costing"))
        assertEquals("km", json.getString("units"))
        assertEquals("pt-BR", json.getString("language"))
        assertEquals("instructions", json.getString("directions_type"))
        assertEquals("polyline6", json.getString("shape_format"))
        assertEquals(2, json.getInt("alternates"))
        val locations = json.getJSONArray("locations")
        assertEquals(2, locations.length())
        assertEquals(-19.9167, locations.getJSONObject(0).getDouble("lat"), 1e-9)
    }

    @Test
    fun `avoidTolls zera use_tolls`() {
        val req =
            request.copy(
                options = RouteOptions(avoidTolls = true, avoidUnpaved = true),
            )
        val json = JSONObject(ValhallaRequestFactory.build(req))
        val auto = json.getJSONObject("costing_options").getJSONObject("auto")
        assertEquals(0.0, auto.getDouble("use_tolls"), 0.001)
        assertTrue(auto.getBoolean("exclude_unpaved"))
    }

    @Test
    fun `sem opcoes usa pedagio medio e nao exclui terra`() {
        val json = JSONObject(ValhallaRequestFactory.build(request))
        val auto = json.getJSONObject("costing_options").getJSONObject("auto")
        assertEquals(0.5, auto.getDouble("use_tolls"), 0.001)
        assertFalse(auto.getBoolean("exclude_unpaved"))
    }

    @Test
    fun `alternates limitado a 2`() {
        val req = request.copy(maxAlternatives = 10)
        val json = JSONObject(ValhallaRequestFactory.build(req))
        assertEquals(2, json.getInt("alternates"))
    }
}
