<?php

Route::group(['middleware' => [], 'namespace' => 'Api\ClientLite', 'prefix' => 'clientlite'], function () {
    Route::get('server_config',[
        'uses' => 'ServerConfigController@view',
    ]);
    Route::get('config',[
        'uses' => 'ServerConfigController@view',
    ]);

    Route::post('token', ['uses' => 'Auth\AccessTokenController@token']);
    Route::post('refresh', ['uses' => 'Auth\AccessTokenController@refresh']);
    Route::post('forgot', ['uses' => 'Auth\ForgotPasswordController@store']);

    Route::group(['middleware' => ['auth:api', 'active_subscription']], function () {

        // PARCHE SOLTELEMATIC MOBILE 11 -- logout revoca el access token actual y sus refresh tokens.
        Route::post('logout', [
            'uses' => function (\Illuminate\Http\Request $request) {
                $token = $request->user() ? $request->user()->token() : null;
                if ($token) {
                    \Illuminate\Support\Facades\DB::table('oauth_refresh_tokens')
                        ->where('access_token_id', $token->id)
                        ->update(['revoked' => true]);
                    $token->revoke();
                }
                return \Illuminate\Support\Facades\Response::json([], 201);
            }
        ]);

        Route::get('user', ['uses' => 'SettingsController@get']);
        Route::get('user/settings', ['uses' => 'SettingsController@view']);
        Route::post('user/settings', ['uses' => 'SettingsController@store']);
        Route::post('user/fcm_token', ['uses' => 'SettingsController@setFcmToken']);
        // PARCHE SOLTELEMATIC MOBILE 13 -- borrar el token FCM de este telefono.
        Route::post('user/fcm_token/delete', ['uses' => 'SettingsController@deleteFcmToken']);

        Route::get('devices', ['uses' => 'DevicesController@devices']);
        Route::get('devices/groups', ['uses' => 'DevicesController@groups']);
        Route::get('devices/map', ['uses' => 'DevicesController@map']);
        Route::get('devices/latest', ['uses' => 'DevicesController@latest']);
        Route::get('device/{device_id}', ['uses' => 'DevicesController@get']);
        Route::post('devices/active', ['uses' => 'DevicesController@active']);

        Route::get('commands', ['uses' => 'SendCommandController@view']);
        Route::post('commands', ['uses' => 'SendCommandController@store']);

        Route::get('history', ['uses' => 'HistoryController@get']);

        Route::get('address', ['uses' => 'AddressController@get']);

        Route::get('events', ['uses' => 'EventsController@index']);
        Route::get('geofences/map', ['uses' => 'GeofencesController@map']);
        Route::post('geofences', ['uses' => 'GeofencesController@store']);
        Route::delete('geofences/{id}', ['uses' => 'GeofencesController@destroy']);
        
        // PARCHE SOLTELEMATIC MOBILE -- compartir ubicacion por enlace temporal.
        Route::get('sharing', ['uses' => 'SharingController@index']);
        Route::post('sharing', ['uses' => 'SharingController@store']);
        Route::delete('sharing/{id}', ['uses' => 'SharingController@destroy']);
        Route::get('pois/map', ['uses' => 'PoisController@map']);
        Route::get('routes/map', ['uses' => 'RoutesController@map']);
        
        // PARCHE SOLTELEMATIC MOBILE -- servicios de mantenimiento.
        Route::get('device/{device_id}/services', ['uses' => 'ServicesController@index']);
        Route::get('device/{device_id}/services/create', ['uses' => 'ServicesController@create']);
        Route::post('device/{device_id}/services', ['uses' => 'ServicesController@store']);
        Route::put('services/{service_id}', ['uses' => 'ServicesController@update']);
        Route::delete('services/{service_id}', ['uses' => 'ServicesController@destroy']);
        
        // PARCHE SOLTELEMATIC MOBILE -- informes descargables.
        Route::get('reports/types', ['uses' => 'ReportsController@types']);
        Route::post('reports/generate', ['uses' => 'ReportsController@generate']);

        // PARCHE SOLTELEMATIC MOBILE -- series temporales de parametros para graficar.
        Route::get('parameters', ['uses' => 'ParametersController@get']);

        // PARCHE SOLTELEMATIC MOBILE -- gestion de alertas. alerts/form va ANTES de alerts/{id}.
        Route::get('alerts', ['uses' => 'AlertsController@index']);
        Route::get('alerts/form', ['uses' => 'AlertsController@form']);
        Route::get('alerts/{id}/form', ['uses' => 'AlertsController@form']);
        Route::post('alerts', ['uses' => 'AlertsController@store']);
        Route::put('alerts/{id}', ['uses' => 'AlertsController@update']);
        Route::delete('alerts/{id}', ['uses' => 'AlertsController@destroy']);
        Route::post('alerts/active', ['uses' => 'AlertsController@active']);
    });
});

Route::group(['middleware' => [], 'namespace' => 'Api\TrackerLite', 'prefix' => 'trackerlite'], function () {

    Route::get('server_config',[
        'uses' => 'ServerConfigController@view',
    ]);

    Route::post('token', ['uses' => 'Auth\AccessTokenController@token']);
    Route::post('refresh', ['uses' => 'Auth\AccessTokenController@refresh']);

    Route::group(['middleware' => ['auth.tracker:token']], function () {
        Route::get('config', ['uses' => 'ApiController@config']);
        Route::post('fcm_token', ['uses' => 'ApiController@setFcmToken']);
        Route::post('fcm_test', ['uses' => 'ApiController@testFcmToken']);

        Route::get('tasks', ['uses' => 'TasksController@getTasks']);
        Route::get('tasks/statuses', ['uses' => 'TasksController@getStatuses']);
        Route::put('tasks/{id}', ['uses' => 'TasksController@update']);
        Route::get('tasks/signature/{taskStatusId}', ['uses' => 'TasksController@getSignature']);

        Route::get('task-set/{id}', ['uses' => 'TasksSetController@index']);
        Route::get('task-set/{id}/locations', ['uses' => 'TasksSetController@taskSetLocations', 'as' => 'trackerlite.task-set.locations']);
        Route::get('task-set/{id}/{location}/tasks', ['uses' => 'TasksSetController@locationTasks', 'as' => 'trackerlite.task-set-location.tasks']);

        Route::get('chat/init', ['uses' => 'ChatController@initChat']);
        Route::get('chat/users', ['uses' => 'ChatController@getChattableObjects']);
        Route::get('chat/messages', ['uses' => 'ChatController@getMessages', 'as' => 'trackerlite.chat.messages']);
        Route::post('chat/message', ['uses' => 'ChatController@createMessage']);

        Route::post('position/image/upload', ['uses' => 'MediaController@uploadImage']);
        Route::get('media_categories', ['uses' => 'MediaCategoryController@getList']);
    });
});
